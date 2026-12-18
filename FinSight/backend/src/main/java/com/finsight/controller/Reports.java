package com.finsight.controller;

import static com.finsight.controller.Directory.Response.ok;

import com.finsight.analytics.*;
import com.finsight.dsa.*;
import com.finsight.ingestion.*;
import com.finsight.processing.DocumentProcessor.FilingContext;
import com.finsight.service.Db;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.util.*;
import org.springframework.core.io.*;
import org.springframework.http.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class Reports {

  final Db db;
  final Jobs jobs;
  final Storage store;
  final Pipeline flow;
  final ContextDetector detector;
  final Library library;

  public Reports(
    Db db,
    Jobs jobs,
    Storage store,
    Pipeline flow,
    ContextDetector detector,
    Library library
  ) {
    this.db = db;
    this.jobs = jobs;
    this.store = store;
    this.flow = flow;
    this.detector = detector;
    this.library = library;
  }

  long user() {
    return db.count(
      "select id from users where username=?",
      org.springframework.security.core.context.SecurityContextHolder.getContext()
        .getAuthentication()
        .getName()
    );
  }

  record Company(String name, String symbol, String industry, String aliases) {}

  @PostMapping("/companies")
  Object create(@RequestBody Company c) {
    return save(null, c);
  }

  @PutMapping("/companies/{id}")
  Object save(@PathVariable Long id, @RequestBody Company c) {
    if (
      c.name == null ||
      c.name.isBlank() ||
      c.industry == null ||
      c.industry.isBlank() ||
      c.symbol == null ||
      !c.symbol.matches("[A-Z0-9][A-Z0-9&-]{0,30}")
    ) throw new IllegalArgumentException(
      "Enter name, industry and uppercase symbol"
    );
    if (id == null) id = db.insert(
      "insert into companies(name,symbol,industry,aliases) values(?,?,?,?)",
      c.name,
      c.symbol,
      c.industry,
      c.aliases
    );
    else {
      db.update(
        "update companies set name=?,symbol=?,industry=?,aliases=? where id=?",
        c.name,
        c.symbol,
        c.industry,
        c.aliases,
        id
      );
      for (long v : db.queryForList(
        "select id from report_list where company_id=?",
        Long.class,
        id
      ))
        library.refresh(v);
    }
    db.audit(user(), "SAVE", "company", id, c.symbol);
    return company(id);
  }

  @GetMapping("/companies/{id}")
  Object company(@PathVariable long id) {
    return ok(db.row("select * from companies where id=?", id));
  }

  @PatchMapping("/companies/{id}/active")
  Object active(@PathVariable long id, @RequestBody Map<String, Boolean> body) {
    boolean state = body.get("active");
    db.update(
      "update companies set active=?,deleted_at=if(?,null,now()) where id=?",
      state,
      state,
      id
    );
    db.audit(user(), "ACTIVE", "company", id, "" + state);
    return company(id);
  }

  @GetMapping("/companies/{id}/reports")
  Object reports(@PathVariable long id) {
    return ok(
      db.queryForList(
        "select * from report_list where company_id=? order by id desc",
        id
      )
    );
  }

  @GetMapping("/companies/{id}/metrics")
  Object metrics(@PathVariable long id) {
    return ok(
      db.queryForList(
        "select * from current_metrics where company_id=? order by fiscal_year,quarter",
        id
      )
    );
  }

  @GetMapping("/reports")
  Object list(
    @RequestParam Map<String, String> filters,
    @RequestParam(defaultValue = "0") int page,
    @RequestParam(defaultValue = "100") int size
  ) {
    var sql = new StringBuilder("select * from report_list where 1=1");
    List<Object> params = new ArrayList<>();
    Map.of(
      "company",
      "symbol",
      "fy",
      "fiscal_year",
      "quarter",
      "quarter",
      "type",
      "report_type",
      "status",
      "status",
      "provider",
      "source_name"
    ).forEach((key, col) -> {
      if (!filters.getOrDefault(key, "").isBlank()) {
        sql.append(" and " + col + "=?");
        params.add(filters.get(key));
      }
    });
    sql.append(
      "asc".equals(filters.get("sort"))
        ? " order by id asc"
        : " order by id desc"
    );
    sql.append(" limit ? offset ?");
    size = Math.max(1, Math.min(500, size));
    params.add(size);
    params.add(Math.max(0, page) * size);
    return ok(db.queryForList(sql.toString(), params.toArray()));
  }

  @GetMapping("/reports/{id}")
  Object report(@PathVariable long id) {
    var r = db.row("select * from report_list where id=?", id);
    r.put(
      "metrics",
      db.queryForList(
        "select * from financial_metrics m where version_id=? and not exists(select 1 from financial_metrics n where n.replaces_id=m.id)",
        id
      )
    );
    return ok(r);
  }

  @GetMapping("/reports/{id}/versions")
  Object versions(@PathVariable long id) {
    return ok(
      db.queryForList(
        "select * from report_list where document_id=(select document_id from document_versions where id=?) order by version_no desc",
        id
      )
    );
  }

  @GetMapping("/reports/{id}/pages")
  Object pages(@PathVariable long id) {
    return ok(
      db.queryForList(
        "select page_no,char_count from document_pages where version_id=? order by page_no",
        id
      )
    );
  }

  @GetMapping("/reports/{id}/pages/{n}")
  Object page(@PathVariable long id, @PathVariable int n) {
    return ok(
      db.row(
        "select page_no,text from document_pages where version_id=? and page_no=?",
        id,
        n
      )
    );
  }

  @GetMapping("/reports/{id}/file")
  ResponseEntity<Resource> file(@PathVariable long id) throws Exception {
    var p = store.safe(flow.path(id));
    if (!Files.isRegularFile(p)) throw new java.io.FileNotFoundException();
    return ResponseEntity.ok()
      .header("Content-Disposition", "inline; filename=report-" + id + ".pdf")
      .contentType(MediaType.APPLICATION_PDF)
      .body(new FileSystemResource(p));
  }

  @PostMapping("/reports/{id}/reindex")
  Object reindex(@PathVariable long id) {
    return ok(
      jobs.single(
        user(),
        "REPROCESS",
        flow.path(id),
        null,
        flow.context(id),
        id
      )
    );
  }

  @PatchMapping("/reports/{id}/assign")
  Object assign(
    @PathVariable long id,
    @RequestBody FilingContext c
  ) throws Exception {
    detector.check(c);
    if (
      db.count(
        "select count(*) from report_list where id=? and status='NEEDS_REVIEW' and company_id is null",
        id
      ) == 0
    ) throw new IllegalArgumentException(
      "Only unassigned versions may be assigned"
    );
    String copy = store.save(Files.newInputStream(store.safe(flow.path(id))));
    long job = jobs.single(
      user(),
      "ASSIGN:" + id,
      copy,
      db.str("select file_name from document_versions where id=?", id),
      c,
      0
    );
    db.audit(user(), "ASSIGN", "version", id, "Job " + job);
    return ok(job);
  }

  @Transactional
  @PatchMapping("/admin/metrics/{id}")
  Object verify(
    @PathVariable long id,
    @RequestBody Map<String, BigDecimal> body
  ) {
    var old = db.row(
      "select * from financial_metrics where id=? for update",
      id
    );
    BigDecimal value = body.get("value");
    if (value == null) db.update(
      "update financial_metrics set status='VERIFIED' where id=?",
      id
    );
    else {
      if (value.scale() > 4) throw new IllegalArgumentException(
        "Maximum four decimal places"
      );
      db.update(
        "insert into financial_metrics(company_id,document_id,version_id,fiscal_year,quarter,period_end_date,metric_code,value,unit,currency,basis,source_page,source_text,extraction_method,status,confidence_note,replaces_id) select company_id,document_id,version_id,fiscal_year,quarter,period_end_date,metric_code,?,unit,currency,basis,source_page,source_text,'MANUAL','VERIFIED','Admin correction',id from financial_metrics where id=?",
        value,
        id
      );
    }
    db.audit(
      user(),
      value == null ? "VERIFY" : "CORRECT",
      "metric",
      id,
      old.get("value") + " -> " + (value == null ? "verified" : value)
    );
    return ok(true);
  }
}
