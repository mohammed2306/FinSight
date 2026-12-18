package com.finsight.controller;

import static com.finsight.controller.Directory.Response.ok;

import com.finsight.analytics.*;
import com.finsight.dsa.*;
import com.finsight.dsa.SearchEngine.*;
import com.finsight.service.Db;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class Research {

  final Db db;
  final Engine engine;
  final Analysis analysis;
  final com.fasterxml.jackson.databind.ObjectMapper mapper;

  public Research(
    Db db,
    Engine engine,
    Analysis analysis,
    com.fasterxml.jackson.databind.ObjectMapper mapper
  ) {
    this.db = db;
    this.engine = engine;
    this.analysis = analysis;
    this.mapper = mapper;
  }

  @GetMapping("/analytics/metrics")
  Object metrics() {
    return ok(db.queryForList("select * from metric_definitions"));
  }

  @GetMapping("/analytics/coverage")
  Object coverage() {
    return ok(
      db.queryForList(
        "select id,symbol,quarter,fiscal_year,status,file_missing from report_list where is_active=1"
      )
    );
  }

  @GetMapping("/analytics/dashboard")
  Object dashboard() {
    var counts = db.row(
      "select " +
        "(select count(*) from companies where active=1) companies, " +
        "(select count(distinct company_id) from report_list where is_active=1 and file_missing=0 and company_id is not null) companiesWithReports, " +
        "(select count(*) from companies c where c.active=1 and not exists (select 1 from report_list r where r.company_id=c.id and r.is_active=1 and r.file_missing=0)) companiesMissingReports, " +
        "(select count(*) from filings) discoveredFilings, " +
        "count(*) reports, " +
        "count(case when status='INDEXED' and file_missing=0 then 1 end) indexed, " +
        "count(case when status='NEEDS_REVIEW' or file_missing=1 then 1 end) review, " +
        "count(case when status='INDEXING' then 1 end) pending, " +
        "(select count(*) from jobs where failed>0) failed " +
      "from report_list where is_active=1"
    );
    var companyCoverage = db.queryForList(
      "select c.id, c.name, c.symbol, c.industry, " +
        "(select count(*) from filings f where f.company_id=c.id) discovered, " +
        "(select count(*) from report_list r where r.company_id=c.id and r.file_missing=0) downloaded, " +
        "(select count(*) from report_list r where r.company_id=c.id and r.is_active=1 and r.status in ('INDEXED','NEEDS_REVIEW')) processed, " +
        "(select count(*) from report_list r where r.company_id=c.id and r.is_active=1 and r.status='INDEXED' and r.file_missing=0) indexed, " +
        "exists(select 1 from report_list r where r.company_id=c.id and r.is_active=1 and r.file_missing=0) verified, " +
        "(select max(f.created_at) from filings f where f.company_id=c.id) lastScan " +
      "from companies c where c.active=1 order by c.id"
    );
    var fyCoverage = db.queryForList(
      "select fiscal_year, count(*) count from report_list where is_active=1 and file_missing=0 and fiscal_year is not null group by fiscal_year order by fiscal_year desc"
    );
    return ok(
      Map.of(
        "counts",
        counts,
        "companyCoverage",
        companyCoverage,
        "fyCoverage",
        fyCoverage,
        "recent",
        db.queryForList(
          "select * from report_list where is_active=1 order by id desc limit 8"
        ),
        "activity",
        db.queryForList(
          "select id,type,status,discovered,processed,failed,started_at,finished_at from jobs order by id desc limit 8"
        ),
        "sources",
        db.queryForList(
          "select code as source, display_name, enabled, configured, available, auth_status, last_checked_at, last_error, config_hint from acquisition_providers order by field(code,'BSE','COMPANY_IR','NSE','LICENSED_API','INBOX','UPLOAD')"
        )
      )
    );
  }

  @GetMapping("/analytics/companies/{id}/trends")
  Object trend(
    @PathVariable long id,
    @RequestParam String metric,
    @RequestParam(defaultValue = "CONSOLIDATED") String basis
  ) {
    return ok(
      db.queryForList(
        "select * from current_metrics where company_id=? and metric_code=? and basis=? order by fiscal_year,quarter",
        id,
        metric,
        basis
      )
    );
  }

  @PostMapping("/analytics/compare")
  Object compare(@RequestBody Analysis.Compare c) {
    if (
      c.companies() == null ||
      c.companies().isEmpty() ||
      c.companies().size() > 50 ||
      c.metric() == null ||
      c.fy() == null ||
      !c.fy().matches("FY20\\d\\d-\\d\\d") ||
      c.quarter() == null ||
      !c.quarter().matches("Q[1-4]")
    ) throw new IllegalArgumentException("Select companies, period and metric");
    return ok(analysis.compare(c));
  }

  long user() {
    return db.count(
      "select id from users where username=?",
      org.springframework.security.core.context.SecurityContextHolder.getContext()
        .getAuthentication()
        .getName()
    );
  }

  @GetMapping("/search/history")
  Object history() {
    return ok(
      db.queryForList(
        "select query_text,result_count,created_at from search_history where user_id=? order by id desc limit 15",
        user()
      )
    );
  }

  @GetMapping("/search/suggestions")
  Object suggest(@RequestParam String prefix) {
    return ok(engine.suggest(prefix));
  }

  @GetMapping("/search/saved")
  Object savedSearches() {
    return ok(
      db.queryForList(
        "select id,name,query_text,filters_json,created_at from saved_searches where user_id=? order by id desc",
        user()
      )
    );
  }

  @PostMapping("/search/saved")
  Object saveSearch(@RequestBody Map<String, String> body) {
    String name = Objects.toString(body.get("name"), "").trim();
    String queryText = Objects.toString(body.get("query_text"), "").trim();
    if (name.isBlank() || queryText.isBlank()) {
      throw new IllegalArgumentException("Provide name and query_text");
    }
    long id = db.insert(
      "insert into saved_searches(user_id,name,query_text,filters_json) values(?,?,?,?)",
      user(),
      name,
      queryText,
      body.get("filters_json")
    );
    return ok(id);
  }

  @DeleteMapping("/search/saved/{id}")
  Object deleteSavedSearch(@PathVariable long id) {
    db.update(
      "delete from saved_searches where id=? and user_id=?",
      id,
      user()
    );
    return ok(true);
  }

  @GetMapping("/search")
  Object search(
    @RequestParam String q,
    @RequestParam Map<String, String> f,
    @RequestParam(defaultValue = "false") boolean includeOld,
    @RequestParam(defaultValue = "0") int page,
    @RequestParam(defaultValue = "10") int size
  ) throws Exception {
    if (
      page < 0 ||
      page > 1000 ||
      size < 1 ||
      size > 100 ||
      q.isBlank() ||
      q.length() > 500
    ) throw new IllegalArgumentException("Check search or page size");
    var companiesList = db.queryForList("select * from companies where active=1");
    var parsed = FinancialQuery.parse(q, companiesList);
    var output = new LinkedHashMap<String, Object>();
    output.put("parsed", parsed);
    String fy = f.get("fy"),
      quarter = f.get("quarter"),
      symbol = f.get("company"),
      rType = f.get("type"),
      provider = f.get("provider"),
      statusFilter = f.get("status"),
      sort = f.getOrDefault("sort", "relevance");
    String term;
    if (parsed == null) {
      var matchedCos = !q.matches("(?s).*(?:[()\"]|\\b(?:AND|OR|NOT)\\b).*")
        ? FinancialQuery.companies(q, companiesList)
        : List.<String>of();
      if (matchedCos.size() == 1 && (symbol == null || symbol.isBlank())) {
        symbol = matchedCos.get(0);
        term = "financial OR revenue OR profit OR results OR report OR income";
      } else {
        term = q;
      }
    } else if (parsed.metric() != null) {
      term = Words.concepts
        .entrySet()
        .stream()
        .filter(e -> e.getValue().equals("@" + parsed.metric()))
        .findFirst()
        .map(Map.Entry::getKey)
        .orElse(q);
    } else {
      term = "financial OR revenue OR profit OR results OR report OR income";
    }
    if (parsed != null) {
      if ((fy == null || fy.isBlank()) && parsed.fy() != null) fy = parsed.fy();
      if ((quarter == null || quarter.isBlank()) && parsed.quarter() != null)
        quarter = parsed.quarter();
      if ((symbol == null || symbol.isBlank()) && parsed.companies().size() == 1)
        symbol = parsed.companies().get(0);
      String detectedType = FinancialQuery.reportType(q);
      if ((rType == null || rType.isBlank()) && detectedType != null)
        rType = detectedType;
      var answers = new ArrayList<Object>();
      if (parsed.metric() != null) {
        for (String s : parsed.companies()) {
          if (
            "GROWTH".equals(parsed.operation()) &&
            fy != null &&
            !fy.isBlank() &&
            quarter != null &&
            !quarter.isBlank()
          ) {
            for (String b : List.of("CONSOLIDATED", "STANDALONE"))
              answers.addAll(
                analysis.compare(
                  new Analysis.Compare(
                    List.of(
                      db.count("select id from companies where symbol=?", s)
                    ),
                    parsed.metric(),
                    fy,
                    quarter,
                    b
                  )
                )
              );
          } else for (var row : db.queryForList(
            "select m.*,r.report_type from current_metrics m join report_list r on r.id=m.version_id where m.symbol=? and m.metric_code=? order by m.fiscal_year desc,m.quarter desc",
            s,
            parsed.metric()
          ))
            if (
              Engine.ok(fy, (String) row.get("fiscal_year")) &&
              Engine.ok(quarter, (String) row.get("quarter")) &&
              Engine.ok(rType, (String) row.get("report_type"))
            ) answers.add(row);
        }
      }
      output.put("answers", answers);
    }
    var results = engine.search(
      new Query(term, symbol, fy, quarter, rType, includeOld),
      500
    );
    // Fallback: if strict FY/quarter filter yielded 0 hits on a parsed query, relax period filter so user still sees relevant company reports
    if (results.total() == 0 && parsed != null && (fy != null || quarter != null)) {
      results = engine.search(
        new Query(term, symbol, null, null, rType, includeOld),
        500
      );
    }
    // Group hits by version_id into Report Intelligence Cards
    Map<Long, List<Hit>> byVersion = new LinkedHashMap<>();
    for (Hit h : results.hits()) {
      byVersion
        .computeIfAbsent(h.page().version(), k -> new ArrayList<>())
        .add(h);
    }
    List<Map<String, Object>> reportCards = new ArrayList<>();
    Set<String> companiesRep = new LinkedHashSet<>();
    Set<String> periodsRep = new LinkedHashSet<>();
    int metricsCount = 0;
    for (var entry : byVersion.entrySet()) {
      long vid = entry.getKey();
      var metaRows = db.queryForList(
        "select * from report_list where id=?",
        vid
      );
      if (metaRows.isEmpty()) continue;
      var meta = metaRows.get(0);
      if (
        provider != null &&
        !provider.isBlank() &&
        !provider.equalsIgnoreCase(Objects.toString(meta.get("source_name"), ""))
      ) continue;
      if (
        statusFilter != null &&
        !statusFilter.isBlank() &&
        !statusFilter.equalsIgnoreCase(Objects.toString(meta.get("status"), ""))
      ) continue;
      var metrics = db.queryForList(
        "select metric_code,value,unit,currency,basis,source_page from financial_metrics m where version_id=? and not exists(select 1 from financial_metrics n where n.replaces_id=m.id) limit 8",
        vid
      );
      metricsCount += metrics.size();
      if (meta.get("symbol") != null)
        companiesRep.add(meta.get("symbol").toString());
      if (meta.get("fiscal_year") != null)
        periodsRep.add(
          (meta.get("quarter") != null ? meta.get("quarter") + " " : "") +
          meta.get("fiscal_year")
        );
      double topScore = entry
        .getValue()
        .stream()
        .mapToDouble(Hit::score)
        .max()
        .orElse(0.0);
      var card = new LinkedHashMap<String, Object>(meta);
      card.put("metrics", metrics);
      card.put("topScore", topScore);
      card.put(
        "matchingPages",
        entry.getValue().stream().limit(5).toList()
      );
      reportCards.add(card);
    }
    if ("newest".equalsIgnoreCase(sort)) {
      reportCards.sort((a, b) ->
        Objects.toString(b.get("publication_date"), Objects.toString(b.get("created_at"), ""))
          .compareTo(Objects.toString(a.get("publication_date"), Objects.toString(a.get("created_at"), "")))
      );
    } else if ("oldest".equalsIgnoreCase(sort)) {
      reportCards.sort((a, b) ->
        Objects.toString(a.get("publication_date"), Objects.toString(a.get("created_at"), ""))
          .compareTo(Objects.toString(b.get("publication_date"), Objects.toString(b.get("created_at"), "")))
      );
    } else if ("company".equalsIgnoreCase(sort)) {
      reportCards.sort((a, b) ->
        Objects.toString(a.get("name"), "")
          .compareToIgnoreCase(Objects.toString(b.get("name"), ""))
      );
    }
    output.put(
      "dashboard",
      Map.of(
        "totalReports",
        reportCards.size(),
        "companiesRepresented",
        companiesRep.size(),
        "metricsFound",
        metricsCount,
        "periodsCovered",
        periodsRep.stream().limit(6).toList()
      )
    );
    output.put("reports", reportCards);
    output.put("total", results.total());
    output.put(
      "hits",
      results
        .hits()
        .stream()
        .skip((long) page * size)
        .limit(size)
        .toList()
    );
    if (page == 0) db.update(
      "insert into search_history(user_id,query_text,parsed_json,result_count) values(?,?,?,?)",
      user(),
      q,
      mapper.writeValueAsString(parsed),
      reportCards.size()
    );
    return ok(output);
  }
}
