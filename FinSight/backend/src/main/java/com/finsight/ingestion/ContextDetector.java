package com.finsight.ingestion;

import com.finsight.analytics.FinancialQuery;
import com.finsight.processing.DocumentProcessor.FilingContext;
import com.finsight.service.Db;
import java.util.*;
import org.springframework.stereotype.Component;

@Component
public class ContextDetector {

  final Db db;

  public ContextDetector(Db db) {
    this.db = db;
  }

  public static final Set<String> types = Set.of(
    "QUARTERLY_RESULT",
    "HALF_YEARLY",
    "ANNUAL_REPORT",
    "INVESTOR_PRESENTATION",
    "PRESS_RELEASE",
    "OTHER"
  );

  public FilingContext check(FilingContext ctx) {
    if (
      ctx == null ||
      ctx.company() == null ||
      ctx.fy() == null ||
      !ctx.fy().equals(FinancialQuery.fy(ctx.fy())) ||
      !ctx.fy().matches("FY20\\d\\d-\\d\\d") ||
      ctx.quarter() == null ||
      !ctx.quarter().matches("Q[1-4]") ||
      ctx.type() == null ||
      !types.contains(ctx.type()) ||
      db.count(
        "select count(*) from companies where id=? and active=1",
        ctx.company()
      ) != 1
    ) throw new IllegalArgumentException(
      "Select an active company, valid FY, quarter and report type"
    );
    return ctx;
  }

  public FilingContext detect(String file, String first) {
    String text = file.replace('_', ' ') + " " + first;
    var rows = db.queryForList("select * from companies where active=1");
    var symbols = FinancialQuery.companies(text, rows);
    if (symbols.size() != 1) return null;
    String fy = FinancialQuery.fy(text),
      q = FinancialQuery.quarter(text);
    if (fy == null || q == null) return null;
    var periods = java.util.regex.Pattern.compile(
      "(?i)\\b(?:Q[1-4]|(?:FY)?20\\d\\d-\\d\\d|FY\\d\\d)\\b"
    ).matcher(text);
    while (periods.find()) {
      var w = periods.group();
      if (
        !q.equalsIgnoreCase(w) && !fy.equals(FinancialQuery.fy(w))
      ) return null;
    }
    String type = text.toLowerCase(Locale.ROOT).contains("annual report")
      ? "ANNUAL_REPORT"
      : text.toLowerCase(Locale.ROOT).matches("(?s).*half[ -]yearly.*")
        ? "HALF_YEARLY"
        : "QUARTERLY_RESULT";
    return new FilingContext(
      db.count("select id from companies where symbol=?", symbols.get(0)),
      fy,
      q,
      type
    );
  }
}
