package com.finsight.controller;

import static com.finsight.controller.Directory.Response.ok;

import com.finsight.dsa.Engine;
import com.finsight.ingestion.*;
import com.finsight.processing.DocumentProcessor.FilingContext;
import com.finsight.service.Db;
import java.util.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1")
@org.springframework.security.access.prepost.PreAuthorize("hasRole('ADMIN')")
public class Operations {

  final Db db;
  final Jobs jobs;
  final Storage store;
  final Engine engine;
  final ContextDetector detector;
  final AcquisitionService acquisition;

  public Operations(
    Db db,
    Jobs jobs,
    Storage store,
    Engine engine,
    ContextDetector detector,
    AcquisitionService acquisition
  ) {
    this.db = db;
    this.jobs = jobs;
    this.store = store;
    this.engine = engine;
    this.detector = detector;
    this.acquisition = acquisition;
  }

  long user() {
    return db.count(
      "select id from users where username=?",
      org.springframework.security.core.context.SecurityContextHolder.getContext()
        .getAuthentication()
        .getName()
    );
  }

  static Object sourcesList() {
    return List.of(
      Map.of("source", "Inbox", "available", true),
      Map.of("source", "Upload", "available", true),
      Map.of(
        "source",
        "NSE",
        "available",
        false,
        "reason",
        "Unavailable — permitted download unverified. Use local PDFs."
      )
    );
  }

  @GetMapping("/ingestion/sources")
  Object sources() {
    return ok(acquisition.listProviders());
  }

  @PostMapping("/ingestion/sources/check")
  Object checkSources() {
    return ok(acquisition.checkAllProviders());
  }

  @PostMapping("/ingestion/fetch")
  Object fetch(@RequestBody(required = false) Map<String, Object> body) {
    String mode = body == null
      ? "FETCH_ALL"
      : Objects.toString(body.get("mode"), "FETCH_ALL");
    Long companyId =
      body != null && body.get("companyId") instanceof Number n
        ? n.longValue()
        : null;
    String provider = body == null
      ? null
      : Objects.toString(body.get("provider"), "");
    if (provider.isBlank()) provider = null;
    return ok(acquisition.startAcquisition(user(), mode, companyId, provider));
  }

  @GetMapping("/ingestion/jobs/{id}/companies")
  Object jobCompanies(@PathVariable long id) {
    return ok(
      db.queryForList(
        "select * from job_company_results where job_id=? order by company_id",
        id
      )
    );
  }

  @PostMapping("/ingestion/scan")
  Object scan(@RequestBody(required = false) Map<String, String> body) {
    String src = body == null ? "INBOX" : body.getOrDefault("source", "INBOX");
    if (List.of("BSE", "COMPANY_IR", "NSE", "LICENSED_API").contains(src)) {
      return ok(acquisition.startAcquisition(user(), "FETCH_PROVIDER", null, src));
    }
    return ok(jobs.scan(user(), null));
  }

  @PostMapping("/ingestion/companies/{id}/scan")
  Object scanOne(@PathVariable long id) {
    return ok(jobs.scan(user(), id));
  }

  @PostMapping("/ingestion/upload")
  Object upload(
    @RequestParam MultipartFile file,
    @RequestParam Long company,
    @RequestParam String fy,
    @RequestParam String quarter,
    @RequestParam String type
  ) throws Exception {
    String name = Objects.toString(file.getOriginalFilename(), "").replaceAll(
      "[^a-zA-Z0-9._-]",
      "_"
    );
    if (
      file.isEmpty() ||
      !name.toLowerCase().endsWith(".pdf") ||
      name.length() > 200 ||
      !Set.of("application/pdf", "application/octet-stream").contains(
        Objects.toString(file.getContentType(), "")
      )
    ) throw new IllegalArgumentException("Select a PDF");
    var ctx = detector.check(new FilingContext(company, fy, quarter, type));
    String ref = store.save(file.getInputStream());
    return ok(jobs.single(user(), "UPLOAD", ref, name, ctx, 0));
  }

  @GetMapping("/ingestion/jobs")
  Object list() {
    return ok(db.queryForList("select * from jobs order by id desc limit 100"));
  }

  @GetMapping("/ingestion/jobs/{id}")
  Object job(@PathVariable long id) {
    return ok(db.row("select * from jobs where id=?", id));
  }

  @GetMapping("/ingestion/jobs/{id}/items")
  Object items(@PathVariable long id) {
    return ok(
      db.queryForList(
        "select i.id,i.filename,i.stage,i.message,i.status,i.updated_at,i.version_id,v.reason from job_items i left join document_versions v on v.id=i.version_id where i.job_id=?",
        id
      )
    );
  }

  @PostMapping("/ingestion/jobs/{id}/cancel")
  Object cancel(@PathVariable long id) {
    jobs.cancel(id);
    return ok(id);
  }

  @PostMapping("/ingestion/jobs/{id}/retry")
  Object retry(@PathVariable long id) {
    return ok(jobs.retry(user(), id));
  }

  @GetMapping("/admin/system-status")
  Object system() {
    return ok(Map.of("system", jobs.stats(), "index", engine.stats()));
  }

  @GetMapping("/admin/ingestion-logs")
  Object logs() {
    return ok(
      db.queryForList("select * from ingestion_logs order by id desc limit 200")
    );
  }

  @GetMapping("/admin/audit-log")
  Object audit() {
    return ok(
      db.queryForList("select * from audit_log order by id desc limit 200")
    );
  }

  @GetMapping("/admin/settings")
  Object settings() {
    return ok(db.queryForList("select * from system_settings"));
  }

  @PutMapping("/admin/settings")
  Object change(@RequestBody Map<String, Integer> body) {
    int delay = body.getOrDefault("stability_seconds", -1);
    if (delay < 1 || delay > 60) throw new IllegalArgumentException(
      "Use 1–60 seconds"
    );
    db.update(
      "update system_settings set setting_value=? where setting_key='stability_seconds'",
      delay
    );
    db.audit(user(), "UPDATE", "stability_seconds", 0, "" + delay);
    return settings();
  }
}
