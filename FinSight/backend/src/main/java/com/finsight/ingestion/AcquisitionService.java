package com.finsight.ingestion;

import com.finsight.ingestion.FinancialReportProvider.*;
import com.finsight.processing.DocumentProcessor.FilingContext;
import com.finsight.service.Db;
import java.io.ByteArrayInputStream;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class AcquisitionService {

  private static final Logger LOG = LoggerFactory.getLogger(
    AcquisitionService.class
  );

  private final Db db;
  private final Storage store;
  private final Pipeline pipeline;
  private final Map<String, FinancialReportProvider> providers;
  private final ExecutorService executor = Executors.newSingleThreadExecutor();

  public AcquisitionService(
    Db db,
    Storage store,
    Pipeline pipeline,
    List<FinancialReportProvider> providerList
  ) {
    this.db = db;
    this.store = store;
    this.pipeline = pipeline;
    Map<String, FinancialReportProvider> map = new LinkedHashMap<>();
    for (var p : providerList) map.put(p.code(), p);
    this.providers = map;
  }

  public List<Map<String, Object>> listProviders() {
    return db.queryForList(
      "select * from acquisition_providers order by field(code,'BSE','COMPANY_IR','NSE','LICENSED_API','INBOX','UPLOAD')"
    );
  }

  public List<Map<String, Object>> checkAllProviders() {
    for (var code : List.of("BSE", "COMPANY_IR", "NSE", "LICENSED_API")) {
      var p = providers.get(code);
      if (p == null) continue;
      ProviderStatus st = p.checkAvailability();
      db.update(
        "update acquisition_providers set configured=?, available=?, auth_status=?, last_checked_at=now(), last_success_at=if(?, now(), last_success_at), last_error=? where code=?",
        st.configured(),
        st.available(),
        st.authStatus(),
        st.available(),
        st.available() ? null : st.message(),
        code
      );
    }
    return listProviders();
  }

  public long startAcquisition(
    long userId,
    String mode,
    Long companyId,
    String providerCode
  ) {
    String jobType = mode == null ? "FETCH_ALL" : mode;
    long jobId = db.insert(
      "insert into jobs(type,status,requested_by) values(?,'QUEUED',?)",
      jobType,
      userId
    );
    executor.submit(() -> runJob(jobId, jobType, companyId, providerCode));
    return jobId;
  }

  private void runJob(
    long jobId,
    String jobType,
    Long companyId,
    String providerCode
  ) {
    try {
      db.update("update jobs set status='RUNNING' where id=?", jobId);
      List<CompanyConfig> targets = loadTargets(jobType, companyId);
      for (var c : targets) {
        db.update(
          "insert ignore into job_company_results(job_id,company_id,symbol,company_name,status) values(?,?,?,?,'PENDING')",
          jobId,
          c.id(),
          c.symbol(),
          c.name()
        );
      }
      List<String> providerOrder = resolveProviders(providerCode);
      int totalDiscovered = 0,
        totalProcessed = 0,
        totalDup = 0,
        totalFailed = 0;

      for (var c : targets) {
        if (isCancelled(jobId)) break;
        db.update(
          "update job_company_results set status='RUNNING' where job_id=? and company_id=?",
          jobId,
          c.id()
        );
        LocalDate to = LocalDate.now();
        LocalDate from = resolveFromDate(jobType, c.id(), to);
        CompanyOutcome outcome = acquireForCompany(
          jobId,
          c,
          providerOrder,
          from,
          to,
          jobType,
          providerCode == null || providerCode.isBlank()
        );
        totalDiscovered += outcome.discovered;
        totalProcessed += outcome.processed;
        totalDup += outcome.duplicates;
        totalFailed += outcome.failed;
        db.update(
          "update jobs set discovered=?,processed=?,skipped_duplicate=?,failed=?,revision=revision+1 where id=?",
          totalDiscovered,
          totalProcessed,
          totalDup,
          totalFailed,
          jobId
        );
      }

      String finalStatus = isCancelled(jobId)
        ? "CANCELLED"
        : totalFailed > 0
          ? "COMPLETED_WITH_ERRORS"
          : "COMPLETED";
      db.update(
        "update jobs set status=?,finished_at=now(),revision=revision+1 where id=? and status='RUNNING'",
        finalStatus,
        jobId
      );
    } catch (Exception e) {
      LOG.error("Acquisition job {} failed", jobId, e);
      db.update(
        "update jobs set status='FAILED',failed=failed+1,finished_at=now() where id=?",
        jobId
      );
      log(jobId, null, 0, "ERROR", e.getMessage(), null);
    }
  }

  private List<CompanyConfig> loadTargets(String jobType, Long companyId) {
    String sql =
      "select id,symbol,name,bse_code,ir_url,aliases from companies where active=1";
    if ("FETCH_COMPANY".equals(jobType) && companyId != null) {
      sql += " and id=" + companyId;
    } else if ("FETCH_MISSING".equals(jobType)) {
      sql +=
        " and id not in (select distinct f.company_id from filings f join documents d on d.filing_id=f.id join document_versions v on v.id=d.active_version_id where f.company_id is not null and v.is_active=1 and v.file_missing=0)";
    } else if ("RETRY_FAILED_COMPANIES".equals(jobType)) {
      sql +=
        " and (id in (select company_id from job_company_results where status='FAILED') or id not in (select distinct f.company_id from filings f join documents d on d.filing_id=f.id join document_versions v on v.id=d.active_version_id where f.company_id is not null and v.is_active=1 and v.file_missing=0))";
    }
    sql += " order by id";
    return db
      .queryForList(sql)
      .stream()
      .map(r ->
        new CompanyConfig(
          ((Number) r.get("id")).longValue(),
          (String) r.get("symbol"),
          (String) r.get("name"),
          (String) r.get("bse_code"),
          (String) r.get("ir_url"),
          (String) r.get("aliases")
        )
      )
      .toList();
  }

  private List<String> resolveProviders(String providerCode) {
    if (providerCode != null && !providerCode.isBlank()) {
      return List.of(providerCode.toUpperCase(Locale.ROOT));
    }
    List<String> enabled = db.queryForList(
      "select code from acquisition_providers where enabled=1 and code in ('COMPANY_IR','BSE','NSE','LICENSED_API') order by field(code,'COMPANY_IR','BSE','NSE','LICENSED_API')",
      String.class
    );
    return enabled.isEmpty() ? List.of("COMPANY_IR", "BSE", "NSE") : enabled;
  }

  private LocalDate resolveFromDate(
    String jobType,
    long companyId,
    LocalDate to
  ) {
    if ("FETCH_NEW_FY27".equals(jobType) || "FETCH_NEW".equals(jobType)) {
      return LocalDate.of(2026, 4, 1);
    }
    if ("FETCH_INITIAL".equals(jobType) || "HISTORICAL_IMPORT".equals(jobType)) {
      return LocalDate.of(2025, 4, 1);
    }
    if ("FETCH_MISSING".equals(jobType)) {
      return LocalDate.of(2025, 4, 1);
    }
    return to.minusYears(1);
  }

  record CompanyOutcome(
    int discovered,
    int downloaded,
    int processed,
    int duplicates,
    int failed
  ) {}

  private CompanyOutcome acquireForCompany(
    long jobId,
    CompanyConfig c,
    List<String> providerOrder,
    LocalDate from,
    LocalDate to,
    String jobType,
    boolean allowRecovery
  ) {
    int discovered = 0,
      downloaded = 0,
      processed = 0,
      duplicates = 0,
      failed = 0;
    List<String> errors = new ArrayList<>();
    boolean isInitial =
      "FETCH_INITIAL".equals(jobType) || "HISTORICAL_IMPORT".equals(jobType);
    boolean isFy27 =
      "FETCH_NEW_FY27".equals(jobType) || "FETCH_NEW".equals(jobType);
    String targetFy = isFy27 ? "FY2026-27" : isInitial ? "FY2025-26" : null;
    int maxPerCompany = isInitial ? 3 : 5;

    for (String pCode : providerOrder) {
      if (isCancelled(jobId)) break;
      var provider = providers.get(pCode);
      if (provider == null) continue;
      try {
        List<DiscoveredFiling> allFilings = provider.discoverFilings(
          c,
          from,
          to
        );
        List<DiscoveredFiling> filings = allFilings
          .stream()
          .filter(f -> targetFy == null || targetFy.equals(f.fiscalYear()))
          .toList();
        discovered += filings.size();
        for (var f : filings) {
          if (isCancelled(jobId) || processed >= maxPerCompany) break;
          if (isDuplicateFiling(c.id(), f)) {
            duplicates++;
            continue;
          }
          long itemId = db.insert(
            "insert into job_items(job_id,filename,path_ref,context_json,status,stage,message) values(?,?,?,?, 'RUNNING', 1, ?)",
            jobId,
            c.symbol() + "_" + f.providerCode() + ".pdf",
            f.pdfUrl(),
            "{}",
            "Downloading from " + f.providerCode()
          );
          try {
            byte[] pdfBytes = provider.downloadPdf(f, c);
            downloaded++;
            String tempRef = store.save(new ByteArrayInputStream(pdfBytes));
            Path tempPath = store.safe(tempRef);
            String fy = f.fiscalYear() != null
              ? f.fiscalYear()
              : (targetFy != null ? targetFy : BseProvider.inferFy(to));
            String quarter = f.quarter() != null ? f.quarter() : "NA";
            String type = f.reportType() != null
              ? f.reportType()
              : "QUARTERLY_RESULT";
            FilingContext ctx = new FilingContext(c.id(), fy, quarter, type);
            String fileName =
              c.symbol() +
              "_" +
              quarter +
              "_" +
              fy +
              "_" +
              f.providerCode() +
              ".pdf";
            String result = pipeline.run(
              itemId,
              tempPath,
              fileName,
              ctx,
              f.providerCode(),
              0,
              stage ->
                db.update(
                  "update job_items set stage=? where id=?",
                  stage,
                  itemId
                )
            );
            updateFilingMetadata(c.id(), ctx, f, itemId);
            if ("DUPLICATE".equals(result)) {
              duplicates++;
              db.update(
                "update job_items set status='DUPLICATE',message='Duplicate SHA-256' where id=?",
                itemId
              );
            } else {
              processed++;
              db.update(
                "update job_items set status=?,message=? where id=?",
                result,
                "Processed from " + f.providerCode(),
                itemId
              );
            }
          } catch (Exception ex) {
            failed++;
            String msg = safeMsg(ex);
            errors.add(pCode + ": " + msg);
            db.update(
              "update job_items set status='FAILED',message=? where id=?",
              msg,
              itemId
            );
            log(jobId, itemId, 2, "ERROR", msg, f.pdfUrl());
          }
        }
        if (processed >= maxPerCompany || (!isInitial && (processed > 0 || duplicates > 0))) {
          db.update(
            "update acquisition_providers set available=1, last_checked_at=now(), last_success_at=now(), last_error=null where code=?",
            pCode
          );
          break;
        }
      } catch (Exception ex) {
        String msg = safeMsg(ex);
        errors.add(pCode + ": " + msg);
        log(jobId, null, 1, "WARN", pCode + " for " + c.symbol() + ": " + msg, null);
      }
    }

    String status = processed > 0
      ? "COMPLETED"
      : duplicates > 0 && failed == 0
        ? "UP_TO_DATE"
        : failed > 0
          ? "FAILED"
          : isFy27
            ? "NO_NEW_FY27"
            : "NO_FILINGS";
    String errSummary = isFy27 && processed == 0 && duplicates == 0 && errors.isEmpty()
      ? "No new FY 2026–27 report currently available."
      : errors.isEmpty()
        ? null
        : String.join("; ", errors.stream().distinct().limit(3).toList());
    if (errSummary != null && errSummary.length() > 490) {
      errSummary = errSummary.substring(0, 490);
    }
    db.update(
      "update job_company_results set discovered=?,downloaded=?,processed=?,duplicates=?,failed=?,status=?,error_message=? where job_id=? and company_id=?",
      discovered,
      downloaded,
      processed,
      duplicates,
      failed,
      status,
      errSummary,
      jobId,
      c.id()
    );
    return new CompanyOutcome(
      discovered,
      downloaded,
      processed,
      duplicates,
      failed
    );
  }

  private boolean isDuplicateFiling(long companyId, DiscoveredFiling f) {
    if (
      f.providerDocumentId() != null &&
      db.count(
        "select count(*) from filings where company_id=? and source_name=? and provider_document_id=?",
        companyId,
        f.providerCode(),
        f.providerDocumentId()
      ) > 0
    ) return true;
    return (
      f.pdfUrl() != null &&
      db.count(
        "select count(*) from filings where company_id=? and source_url=?",
        companyId,
        f.pdfUrl()
      ) > 0
    );
  }

  private void updateFilingMetadata(
    long companyId,
    FilingContext ctx,
    DiscoveredFiling f,
    long itemId
  ) {
    db.update(
      "update filings set source_url=?, provider_document_id=?, publication_date=?, title=? where company_id=? and fiscal_year=? and quarter=? and report_type=?",
      f.pdfUrl(),
      f.providerDocumentId(),
      f.publicationDate() == null
        ? null
        : java.sql.Date.valueOf(f.publicationDate()),
      f.title(),
      companyId,
      ctx.fy(),
      ctx.quarter(),
      ctx.type()
    );
    db.update(
      "update document_versions set acquisition_method=? where id=(select version_id from job_items where id=?)",
      f.providerCode(),
      itemId
    );
  }

  private boolean isCancelled(long jobId) {
    return "CANCELLED".equals(db.str("select status from jobs where id=?", jobId));
  }

  private void log(
    Long jobId,
    Long itemId,
    int stage,
    String level,
    String msg,
    String ref
  ) {
    String m = msg != null && msg.length() > 490 ? msg.substring(0, 490) : msg;
    db.update(
      "insert into ingestion_logs(job_id,item_id,level,stage,message,file_ref) values(?,?,?,?,?,?)",
      jobId,
      itemId,
      level,
      stage,
      m,
      ref
    );
  }

  private static String safeMsg(Exception ex) {
    String m = ex.getMessage();
    return (m == null || m.isBlank()) ? ex.getClass().getSimpleName() : m;
  }
}
