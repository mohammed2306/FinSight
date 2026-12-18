package com.finsight.ingestion;

import static java.nio.file.StandardWatchEventKinds.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.finsight.dsa.Library;
import com.finsight.processing.DocumentProcessor.FilingContext;
import com.finsight.service.Db;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

@Service
public class Jobs {

  final Db db;
  final Pipeline flow;
  final Storage store;
  final Library library;
  final ObjectMapper mapper;
  final ExecutorService producer = Executors.newSingleThreadExecutor(),
    watcher = Executors.newSingleThreadExecutor();
  final ExecutorService pool;
  final List<LinkedBlockingQueue<Task>> queues = new ArrayList<>();
  final Set<Path> pending = ConcurrentHashMap.newKeySet();
  final Set<Long> discovering = ConcurrentHashMap.newKeySet();
  volatile boolean open = true,
    watching;
  WatchService watch;
  static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(
    Jobs.class
  );

  record Task(
    long job,
    long item,
    Path path,
    String filename,
    FilingContext ctx,
    String source,
    long reindex
  ) {}

  public Jobs(
    Db db,
    Pipeline flow,
    Storage store,
    Library library,
    ObjectMapper mapper,
    @Value("${WORKERS:0}") int threads
  ) throws IOException {
    this.db = db;
    this.flow = flow;
    this.store = store;
    this.library = library;
    this.mapper = mapper;
    int n =
      threads > 0
        ? threads
        : Math.min(4, Runtime.getRuntime().availableProcessors());
    pool = Executors.newFixedThreadPool(n);
    for (int i = 0; i < n; i++) queues.add(new LinkedBlockingQueue<>(32));
  }

  public Map<String, Object> stats() {
    return Map.of(
      "watcher",
      watching,
      "workers",
      queues.size(),
      "queue",
      queues.stream().mapToInt(Queue::size).sum(),
      "database",
      "UP",
      "storage",
      Files.isWritable(store.root)
    );
  }

  @EventListener(ApplicationReadyEvent.class)
  public void start() throws Exception {
    db.update(
      "update jobs set status='INTERRUPTED',finished_at=now() where status in ('RUNNING','QUEUED')"
    );
    db.update(
      "update job_items set status='INTERRUPTED' where status in ('RUNNING','QUEUED')"
    );
    library.load();
    for (var queue : queues) pool.submit(() -> consume(queue));
    for (long v : db.queryForList(
      "select id from document_versions where status='INDEXING'",
      Long.class
    ))
      single(null, "REPROCESS", flow.path(v), null, flow.context(v), v);
    watch = FileSystems.getDefault().newWatchService();
    register(store.safe("inbox"));
    register(store.safe("corpus"));
    watcher.submit(this::listen);
  }

  void register(Path dir) throws IOException {
    try (var paths = Files.walk(dir)) {
      for (var p : paths
        .filter(p -> Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS))
        .toList())
        p.register(watch, ENTRY_CREATE, ENTRY_MODIFY, ENTRY_DELETE);
    }
  }

  void listen() {
    watching = true;
    try {
      while (open) {
        var key = watch.take();
        for (var event : key.pollEvents()) {
          try {
            if (event.kind() == OVERFLOW) {
              scan(null, null);
              reconcile();
              continue;
            }
            var dir = (Path) key.watchable();
            var file = dir.resolve((Path) event.context());
            String ref = store.relative(file);
            if (event.kind() == ENTRY_DELETE) {
              missing(ref);
              continue;
            }
            if (Files.isDirectory(file, LinkOption.NOFOLLOW_LINKS)) {
              register(file);
              if (ref.startsWith("inbox/")) scan(null, null);
              else for (var f : new IngestionSource.InboxSource().discover(
                new IngestionSource.ScanRequest(file)
              ))
                if (
                  !store.internal.containsKey(f.file()) && eligible(f.file())
                ) single(
                  null,
                  "CORPUS",
                  store.relative(f.file()),
                  null,
                  null,
                  0
                );
              continue;
            }
            if (
              !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) ||
              pending.contains(file)
            ) continue;
            boolean corpus = ref.startsWith("corpus/");
            if (
              corpus &&
              store.internal.containsKey(file) &&
              com.finsight.processing.Pdf.hash(file).equals(
                store.internal.get(file)
              )
            ) continue;
            if (
              corpus &&
              db.count(
                "select count(*) from document_versions where relative_path=? and status='INDEXING'",
                ref
              ) > 0
            ) continue;
            if (eligible(file)) single(
              null,
              corpus ? "CORPUS" : "WATCH",
              ref,
              null,
              null,
              0
            );
          } catch (Exception e) {
            error(null, null, e);
          }
        }
        if (!key.reset()) LOG.warn("Watch directory no longer available");
      }
    } catch (ClosedWatchServiceException | InterruptedException e) {
      LOG.info("Watcher stopped");
    } finally {
      watching = false;
    }
  }

  void reconcile() throws IOException {
    for (String ref : db.queryForList(
      "select relative_path from document_versions",
      String.class
    ))
      if (!Files.exists(store.safe(ref))) missing(ref);
    for (var f : new IngestionSource.InboxSource().discover(
      new IngestionSource.ScanRequest(store.safe("corpus"))
    ))
      if (eligible(f.file())) single(
        null,
        "CORPUS",
        store.relative(f.file()),
        null,
        null,
        0
      );
  }

  void missing(String ref) {
    for (var row : db.queryForList(
      "select id,relative_path from document_versions where file_missing=0"
    )) {
      String path = row.get("relative_path").toString();
      if (
        (path.equals(ref) || path.startsWith(ref + "/")) &&
        !Files.exists(store.safe(path))
      ) {
        long id = ((Number) row.get("id")).longValue();
        db.update("update document_versions set file_missing=1 where id=?", id);
        library.updateCounts();
        library.refresh(id);
        log(
          null,
          null,
          0,
          "WARN",
          "FILE_MISSING version " + id,
          store.safe(path).getFileName().toString()
        );
      }
    }
  }

  boolean eligible(Path file) {
    String name = file.getFileName().toString();
    if (
      store.relative(file).contains("/.") ||
      file.toFile().isHidden() ||
      name.startsWith(".") ||
      name.startsWith("~$") ||
      !name.toLowerCase().endsWith(".pdf")
    ) {
      log(null, null, 1, "INFO", "IGNORED temporary or non-PDF", name);
      return false;
    }
    return true;
  }

  void log(
    Long job,
    Long item,
    int stage,
    String level,
    String msg,
    String file
  ) {
    db.update(
      "insert into ingestion_logs(job_id,item_id,level,stage,message,file_ref) values(?,?,?,?,?,?)",
      job,
      item,
      level,
      stage,
      msg,
      file
    );
  }

  void error(Long job, Long item, Exception ex) {
    LOG.error("Intake failure", ex);
    String message =
      ex instanceof IllegalArgumentException &&
      ex.getMessage() != null &&
      !ex.getMessage().matches(".*[/\\\\].*")
        ? ex.getMessage()
        : ex.getClass().getSimpleName() +
          " during processing. Check PDF and server logs.";
    log(
      job,
      item,
      item == null
        ? 0
        : (int) db.count("select stage from job_items where id=?", item),
      "ERROR",
      message,
      null
    );
    if (item != null) db.update(
      "update job_items set status='FAILED',message=? where id=?",
      message,
      item
    );
  }

  interface Discovery {
    void run(long id) throws Exception;
  }

  long submit(Long user, String type, Discovery action) {
    if (!open) throw new IllegalStateException("Shutting down");
    long id = db.insert(
      "insert into jobs(type,status,requested_by) values(?,'QUEUED',?)",
      type,
      user
    );
    discovering.add(id);
    producer.submit(() -> {
      try {
        if (
          db.update(
            "update jobs set status='RUNNING' where id=? and status='QUEUED'",
            id
          ) > 0
        ) action.run(id);
      } catch (Exception ex) {
        error(id, null, ex);
        db.update(
          "update jobs set status='FAILED',failed=1,finished_at=now() where id=?",
          id
        );
      } finally {
        discovering.remove(id);
        finish(id);
      }
    });
    return id;
  }

  public long scan(Long user, Long company) {
    return submit(user, company == null ? "SCAN_ALL" : "SCAN_COMPANY", id -> {
      for (var item : new IngestionSource.InboxSource().discover(
        new IngestionSource.ScanRequest(store.safe("inbox"))
      )) {
        Path p = item.file();
        if (!eligible(p)) continue;
        var ctx = flow.detector.detect(store.relative(p), "");
        if (
          company != null && (ctx == null || !company.equals(ctx.company()))
        ) continue;
        enqueue(id, store.relative(p), null, null, "INBOX", 0);
      }
    });
  }

  public long single(
    Long user,
    String type,
    String ref,
    String name,
    FilingContext ctx,
    long existing
  ) {
    return submit(user, type, id ->
      enqueue(id, ref, name, ctx, type, existing)
    );
  }

  void enqueue(
    long id,
    String ref,
    String name,
    FilingContext ctx,
    String source,
    long v
  ) throws Exception {
    Path p = store.safe(ref);
    String filename = name == null ? p.getFileName().toString() : name;
    if (cancelled(id)) return;
    long item = db.insert(
      "insert into job_items(job_id,filename,path_ref,context_json,version_id,status) values(?,?,?,?,?,'QUEUED')",
      id,
      filename,
      ref,
      mapper.writeValueAsString(ctx),
      v == 0 ? null : v
    );
    db.update("update jobs set discovered=discovered+1 where id=?", id);
    log(id, item, 1, "INFO", "Discovered", filename);
    if (!pending.add(p)) {
      db.update(
        "update job_items set status='DUPLICATE',message='Already queued' where id=?",
        item
      );
      return;
    }
    var lane = ctx == null ? flow.detector.detect(ref, "") : ctx;
    int stripe = Math.floorMod(
      lane == null ? filename.hashCode() : lane.company().hashCode(),
      queues.size()
    );
    queues.get(stripe).put(new Task(id, item, p, filename, ctx, source, v));
  }

  public void cancel(long id) {
    db.update(
      "update jobs set status='CANCELLED',finished_at=now() where id=? and status in ('QUEUED','RUNNING')",
      id
    );
    db.update(
      "update job_items set status='CANCELLED' where job_id=? and status='QUEUED'",
      id
    );
  }

  boolean cancelled(long id) {
    return "CANCELLED".equals(db.str("select status from jobs where id=?", id));
  }

  public long retry(long user, long id) {
    var items = db.queryForList(
      "select * from job_items where job_id=? and status in ('FAILED','INTERRUPTED')",
      id
    );
    if (items.isEmpty()) throw new IllegalArgumentException(
      "No failed or interrupted files"
    );
    return submit(user, "RETRY", j -> {
      for (var row : items) {
        String ref = (String) row.get("path_ref");
        enqueue(
          j,
          ref,
          (String) row.get("filename"),
          mapper.readValue(
            (String) row.get("context_json"),
            FilingContext.class
          ),
          ref.startsWith("corpus/") ? "CORPUS" : "RETRY",
          0
        );
      }
    });
  }

  void stage(Task t, int stage) {
    db.update("update job_items set stage=? where id=?", stage, t.item);
    log(t.job, t.item, stage, "INFO", "Stage " + stage, t.filename);
  }

  void consume(LinkedBlockingQueue<Task> queue) {
    while (open || !queue.isEmpty()) {
      try {
        var t = queue.poll(1, TimeUnit.SECONDS);
        if (t == null) continue;
        try {
          if (
            db.update(
              "update job_items set status='RUNNING' where id=? and status='QUEUED'",
              t.item
            ) == 0
          ) continue;
          stage(t, 2);
          long delay =
            db.count(
              "select cast(setting_value as unsigned) from system_settings where setting_key='stability_seconds'"
            ) * 1000;
          if (!store.relative(t.path).startsWith("temp/")) {
            for (int attempt = 0; ; attempt++) {
              var size = Files.size(t.path);
              var stamp = Files.getLastModifiedTime(t.path);
              Thread.sleep(delay);
              if (
                size == Files.size(t.path) &&
                stamp.equals(Files.getLastModifiedTime(t.path))
              ) break;
              if (attempt >= 10) throw new IllegalArgumentException(
                "File still changing. Retry when copy finishes"
              );
            }
          }
          String ref = store.relative(t.path);
          String filename = ref.startsWith("inbox/")
            ? ref.substring(6).replace('/', ' ')
            : t.filename;
          String result = flow.run(
            t.item,
            t.path,
            filename,
            t.ctx,
            t.source,
            t.reindex,
            n -> stage(t, n)
          );
          db.update("update job_items set status=? where id=?", result, t.item);
        } catch (Exception e) {
          error(t.job, t.item, e);
        } finally {
          pending.remove(t.path);
          finish(t.job);
        }
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        return;
      } catch (Exception e) {
        LOG.error("Worker error", e);
      }
    }
  }

  synchronized void finish(long id) {
    var r = db.row(
      "select count(*) total,coalesce(sum(status='FAILED'),0) failed,coalesce(sum(status='DUPLICATE'),0) dup,coalesce(sum(status in ('COMPLETED','NEEDS_REVIEW')),0) done,coalesce(sum(status in ('RUNNING','QUEUED')),0) remaining from job_items where job_id=?",
      id
    );
    if (
      "FAILED".equals(db.str("select status from jobs where id=?", id))
    ) return;
    db.update(
      "update jobs set processed=?,skipped_duplicate=?,failed=?,revision=revision+1 where id=?",
      r.get("done"),
      r.get("dup"),
      r.get("failed"),
      id
    );
    if (
      !discovering.contains(id) && ((Number) r.get("remaining")).intValue() == 0
    ) db.update(
      "update jobs set status=if(failed>0,'COMPLETED_WITH_ERRORS','COMPLETED'),finished_at=now() where id=? and status='RUNNING'",
      id
    );
  }

  @jakarta.annotation.PreDestroy
  public void stop() throws Exception {
    open = false;
    if (watch != null) watch.close();
    watcher.shutdownNow();
    producer.shutdownNow();
    pool.shutdown();
    if (!pool.awaitTermination(15, TimeUnit.SECONDS)) pool.shutdownNow();
  }
}
