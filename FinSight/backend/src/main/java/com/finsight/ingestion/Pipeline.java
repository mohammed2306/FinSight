package com.finsight.ingestion;

import com.finsight.analytics.*;
import com.finsight.dsa.*;
import com.finsight.processing.*;
import com.finsight.processing.DocumentProcessor.*;
import com.finsight.service.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.IntConsumer;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class Pipeline {

  final Db db;
  final Storage store;
  final Pdf pdf;
  final Library library;
  final TransactionTemplate tx;
  final Tables extractor;
  final ContextDetector detector;

  public Pipeline(
    Db db,
    Storage store,
    Pdf pdf,
    Library library,
    TransactionTemplate tx,
    Tables extractor,
    ContextDetector detector
  ) {
    this.db = db;
    this.store = store;
    this.pdf = pdf;
    this.library = library;
    this.tx = tx;
    this.extractor = extractor;
    this.detector = detector;
  }

  record Target(long doc, long version, long previous) {}

  public FilingContext context(long id) {
    var r = db.row("select * from report_list where id=?", id);
    return r.get("company_id") == null
      ? null
      : new FilingContext(
          ((Number) r.get("company_id")).longValue(),
          (String) r.get("fiscal_year"),
          (String) r.get("quarter"),
          (String) r.get("report_type")
        );
  }

  public String path(long id) {
    return db.str("select relative_path from document_versions where id=?", id);
  }

  private synchronized Target reserve(
    long item,
    Path snapshot,
    String original,
    String hash,
    FilingContext c,
    String source,
    long existing
  ) throws Exception {
    if (existing > 0) {
      var r = db.row("select * from document_versions where id=?", existing);
      if (!hash.equals(r.get("sha256"))) throw new IllegalArgumentException(
        "Stored bytes changed; scan as a new version"
      );
      if (
        db.count(
          "select count(*) from document_versions where id=? and (is_active=1 or status in ('INDEXING','FAILED'))",
          existing
        ) == 0
      ) throw new IllegalArgumentException(
        "Only active reports can be rebuilt"
      );
      db.update("update job_items set version_id=? where id=?", existing, item);
      return new Target(
        ((Number) r.get("document_id")).longValue(),
        existing,
        existing
      );
    }
    if (
      c == null &&
      db.count(
        "select count(*) from report_list where company_id is null and sha256=?",
        hash
      ) > 0
    ) return null;
    long doc = tx.execute(status -> {
      Long company = c == null ? null : c.company();
      if (c != null) {
        var ids = db.queryForList(
          "select d.id from documents d join filings f on d.filing_id=f.id where f.company_id=? and f.fiscal_year=? and f.quarter=? and f.report_type=?",
          Long.class,
          company,
          c.fy(),
          c.quarter(),
          c.type()
        );
        if (!ids.isEmpty()) return ids.get(0);
      }
      long f = db.insert(
        "insert into filings(company_id,fiscal_year,quarter,report_type,source_name,status) values(?,?,?,?,?,'RECEIVED')",
        company,
        c == null ? null : c.fy(),
        c == null ? null : c.quarter(),
        c == null ? null : c.type(),
        source
      );
      return db.insert("insert into documents(filing_id) values(?)", f);
    });
    var same = db.queryForList(
      "select id,relative_path,file_missing,status from document_versions where document_id=? and sha256=?",
      doc,
      hash
    );
    if (!same.isEmpty()) {
      var v = same.get(0);
      long id = ((Number) v.get("id")).longValue();
      db.update("update job_items set version_id=? where id=?", id, item);
      var file = store.safe((String) v.get("relative_path"));
      if (!Files.exists(file)) {
        Files.move(snapshot, file, StandardCopyOption.ATOMIC_MOVE);
        db.update("update document_versions set file_missing=0 where id=?", id);
        library.updateCounts();
        library.refresh(id);
      }
      if ("FAILED".equals(v.get("status"))) return new Target(doc, id, id);
      return null;
    }
    int n = (int) db.count(
      "select coalesce(max(version_no),0)+1 from document_versions where document_id=?",
      doc
    );
    String symbol =
      c == null
        ? "UNASSIGNED"
        : db.str("select symbol from companies where id=?", c.company());
    long size = Files.size(snapshot);
    String path = store.publish(
      snapshot,
      symbol,
      c == null ? "UNKNOWN" : c.fy(),
      c == null ? "NA" : c.quarter(),
      c == null ? "OTHER" : c.type(),
      n
    );
    Files.copy(
      store.safe(path),
      store.safe("archive/" + UUID.randomUUID() + "_" + hash + ".pdf")
    );
    long id = db.insert(
      "insert into document_versions(document_id,version_no,file_name,relative_path,sha256,size_bytes,status) values(?,?,?,?,?,?,'INDEXING')",
      doc,
      n,
      original,
      path,
      hash,
      size
    );
    db.update("update job_items set version_id=? where id=?", id, item);
    return new Target(doc, id, 0);
  }

  private void retire(long old, long assigned) {
    tx.executeWithoutResult(s -> {
      db.update(
        "update documents set active_version_id=null where active_version_id=?",
        old
      );
      db.update(
        "update document_versions set is_active=0,status='SUPERSEDED',superseded_at=now(),reason=concat('Assigned to version ',?) where id=?",
        assigned,
        old
      );
    });
  }

  public String run(
    long item,
    Path file,
    String filename,
    FilingContext given,
    String source,
    long existing,
    IntConsumer stage
  ) throws Exception {
    stage.accept(3);
    if (
      Files.size(file) > pdf.max * 1048576L
    ) throw new IllegalArgumentException("File exceeds configured limit");
    Path snapshot = store.safe(store.save(Files.newInputStream(file)));
    pdf.validate(snapshot);
    stage.accept(4);
    String hash = Pdf.hash(snapshot);
    if (source.equals("CORPUS")) {
      var known = db.queryForList(
        "select id,sha256 from document_versions where relative_path=?",
        store.relative(file)
      );
      if (!known.isEmpty()) {
        long vid = ((Number) known.get(0).get("id")).longValue();
        String old = (String) known.get(0).get("sha256");
        if (hash.equals(old)) {
          if (
            db.update(
              "update document_versions set file_missing=0 where id=? and file_missing=1",
              vid
            ) > 0
          ) {
            library.updateCounts();
            library.refresh(vid);
          }
          return "DUPLICATE";
        }
        given = context(vid);
        try (var copies = Files.list(store.safe("archive"))) {
          var backup = copies
            .filter(p -> p.toString().endsWith("_" + old + ".pdf"))
            .findFirst()
            .orElseThrow();
          if (!Pdf.hash(backup).equals(old)) throw new IOException(
            "Archive mismatch"
          );
          String restored = store.save(Files.newInputStream(backup));
          if (!Pdf.hash(file).equals(hash)) throw new IOException(
            "File changed during intake"
          );
          Files.move(
            file,
            store.safe("archive/" + UUID.randomUUID() + "_modified.pdf"),
            StandardCopyOption.ATOMIC_MOVE
          );
          Files.move(
            store.safe(restored),
            file,
            StandardCopyOption.ATOMIC_MOVE
          );
        }
      }
    }
    ProcessingResult preview =
      given == null ? pdf.process(snapshot, null) : null;
    FilingContext c =
      given != null
        ? given
        : detector.detect(
            filename,
            preview.pages().isEmpty() ? "" : preview.pages().get(0).text()
          );
    stage.accept(5);
    Target target = reserve(
      item,
      snapshot,
      filename,
      hash,
      c,
      source.startsWith("ASSIGN:") ? "ASSIGN" : source,
      existing
    );
    if (target == null) {
      if (source.startsWith("ASSIGN:")) retire(
        Long.parseLong(source.substring(7)),
        db.count("select version_id from job_items where id=?", item)
      );
      return "DUPLICATE";
    }
    long id = target.version;
    try {
      stage.accept(6);
      ProcessingResult result =
        preview != null ? preview : pdf.process(store.safe(path(id)), c);
      stage.accept(7);
      var metrics =
        c == null
          ? List.<MetricExtractor.MetricCandidate>of()
          : extractor.extract(result.pages(), c);
      String reason =
        c == null
          ? "Assign company and reporting period"
          : result.reason();
      String companyName = c == null
        ? null
        : db.str("select name from companies where id=?", c.company());
      String companySymbol = c == null
        ? null
        : db.str("select symbol from companies where id=?", c.company());
      String summary = SummaryGenerator.generate(
        companyName,
        companySymbol,
        c,
        result,
        metrics
      );
      String acqMethod = "UPLOAD".equals(source) ? "MANUAL_UPLOAD" : source;
      stage.accept(8);
      var index = result
        .pages()
        .stream()
        .map(p -> Words.index(p.text()))
        .toList();
      stage.accept(9);
      commit(target, result, c, metrics, index, reason, summary, acqMethod);
      if (source.startsWith("ASSIGN:")) retire(
        Long.parseLong(source.substring(7)),
        id
      );
      stage.accept(10);
      return reason == null ? "COMPLETED" : "NEEDS_REVIEW";
    } catch (Exception e) {
      db.update(
        "update document_versions set status='FAILED' where id=? and status='INDEXING'",
        id
      );
      throw e;
    }
  }

  synchronized void commit(
    Target t,
    ProcessingResult result,
    FilingContext c,
    List<MetricExtractor.MetricCandidate> metrics,
    List<Map<String, List<Integer>>> index,
    String reason,
    String summary,
    String acqMethod
  ) {
    long id = t.version;
    long old = tx.execute(status -> {
      long previous = db.count(
        "select coalesce(active_version_id,0) from documents where id=? for update",
        t.doc
      );
      if (
        t.previous > 0 &&
        previous != 0 &&
        previous != id &&
        db.count(
          "select version_no from document_versions where id=?",
          previous
        ) > db.count("select version_no from document_versions where id=?", id)
      ) throw new IllegalStateException("Newer version already active");
      if (previous != 0 && previous != id) db.update(
        "update document_versions set is_active=false,status='SUPERSEDED',superseded_at=now(),revision=revision+1 where id=?",
        previous
      );
      String state = reason == null ? "INDEXED" : "NEEDS_REVIEW";
      db.update(
        "update document_versions set is_active=true,status=?,reason=?,summary=?,acquisition_method=coalesce(acquisition_method,?),page_count=?,title=?,revision=revision+1 where id=?",
        state,
        reason,
        summary,
        acqMethod,
        result.pages().size(),
        result.title(),
        id
      );
      db.update(
        "update documents set active_version_id=? where id=?",
        id,
        t.doc
      );
      db.update(
        "update filings set status=? where id=(select filing_id from documents where id=?)",
        state,
        t.doc
      );
      if (
        db.count(
          "select count(*) from document_pages where version_id=?",
          id
        ) == 0
      ) db.batchUpdate(
        "insert into document_pages(version_id,page_no,text,char_count) values(?,?,?,?)",
        result.pages(),
        50,
        (s, p) -> {
          s.setLong(1, id);
          s.setInt(2, p.number());
          s.setString(3, p.text());
          s.setInt(4, p.text().length());
        }
      );
      if (
        db.count(
          "select count(*) from financial_metrics where version_id=?",
          id
        ) == 0
      ) for (var m : metrics)
        db.update(
          "insert into financial_metrics(company_id,document_id,version_id,fiscal_year,quarter,period_end_date,metric_code,value,unit,currency,basis,source_page,source_text,extraction_method,status,confidence_note) values(?,?,?,?,?,?,?,?,?,'INR',?,?,?,'RULE_TABLE_ROW','EXTRACTED','Explicit quarterly header, unit and basis')",
          c.company(),
          t.doc,
          id,
          m.fy(),
          m.quarter(),
          m.end(),
          m.code(),
          m.value(),
          m.unit(),
          m.basis(),
          m.page(),
          m.line()
        );
      if (c != null) {
        library.persist(id, result.pages(), index);
        var sample = index
          .stream()
          .flatMap(m -> m.keySet().stream())
          .max(Comparator.comparingInt(String::length));
        if (
          sample.isPresent() &&
          db.count(
            "select count(*) from postings p join terms t on t.id=p.term_id where p.version_id=? and t.term=?",
            id,
            sample.get()
          ) == 0
        ) throw new IllegalStateException("Posting verification failed");
      }
      return previous;
    });
    if (c != null) library.refresh(old == id ? 0 : old, id);
  }
}
