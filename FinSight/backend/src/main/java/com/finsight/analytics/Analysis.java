package com.finsight.analytics;

import com.finsight.service.Db;
import java.math.*;
import java.util.*;
import org.springframework.stereotype.Service;

@Service
public class Analysis {

  final Db db;

  public Analysis(Db db) {
    this.db = db;
  }

  public record Compare(
    List<Long> companies,
    String metric,
    String fy,
    String quarter,
    String basis
  ) {}

  public List<Map<String, Object>> compare(Compare query) {
    var out = new ArrayList<Map<String, Object>>();
    for (long company : query.companies) {
      var rows = db.queryForList(
        "select m.*,(m.fiscal_year=r.fiscal_year and m.quarter=r.quarter) primary_period from current_metrics m join report_list r on r.id=m.version_id where m.company_id=? and m.basis=? and m.currency='INR' order by m.fiscal_year,m.quarter,m.version_id desc",
        company,
        query.basis
      );
      var entry = new LinkedHashMap<String, Object>();
      entry.put(
        "symbol",
        db.str("select symbol from companies where id=?", company)
      );
      String fy = query.fy,
        q = query.quarter;
      var current = unique(rows, query.metric, fy, q);
      if (current == null) {
        entry.put(
          "warning",
          "N/A — missing or ambiguous " +
            query.basis +
            " " +
            q +
            " " +
            fy +
            " value"
        );
        out.add(entry);
        continue;
      }
      entry.putAll(current);
      entry.put("normalized", money(current));
      int year = Integer.parseInt(fy.substring(2, 6)) - 1;
      String prev =
        "FY" +
        year +
        "-" +
        String.format(Locale.ROOT, "%02d", (year + 1) % 100);
      int n = Integer.parseInt(q.substring(1));
      var prior = unique(
        rows,
        query.metric,
        n == 1 ? prev : fy,
        n == 1 ? "Q4" : "Q" + (n - 1)
      );
      var last = unique(rows, query.metric, prev, q);
      var revenue = unique(rows, "REVENUE", fy, q);
      var profit = unique(rows, "NET_PROFIT", fy, q);
      var operating = unique(rows, "OPERATING_PROFIT", fy, q);
      ratio(entry, "yoy", current, last, true);
      ratio(entry, "qoq", current, prior, true);
      ratio(entry, "netMargin", profit, revenue, false);
      ratio(entry, "operatingMargin", operating, revenue, false);
      out.add(entry);
    }
    return out;
  }

  static Map<String, Object> unique(
    List<Map<String, Object>> rows,
    String code,
    String fy,
    String q
  ) {
    var list = rows
      .stream()
      .filter(
        r ->
          code.equals(r.get("metric_code")) &&
          fy.equals(r.get("fiscal_year")) &&
          q.equals(r.get("quarter"))
      )
      .toList();
    var primary = list
      .stream()
      .filter(
        r ->
          Boolean.TRUE.equals(r.get("primary_period")) ||
          "1".equals(String.valueOf(r.get("primary_period")))
      )
      .toList();
    if (primary.size() == 1) return primary.get(0);
    return list.size() == 1 ? list.get(0) : null;
  }

  static BigDecimal money(Map<String, Object> m) {
    return m == null
      ? null
      : Maths.rupees((BigDecimal) m.get("value"), (String) m.get("unit"));
  }

  static void ratio(
    Map<String, Object> e,
    String key,
    Map<String, Object> a,
    Map<String, Object> b,
    boolean growth
  ) {
    var value = Maths.percent(money(a), money(b), growth);
    if (value.isPresent()) {
      e.put(key, value.get());
      e.put(key + "Sources", List.of(a, b));
    } else e.put(
      key + "Reason",
      "Missing or ambiguous input, incompatible unit or zero denominator"
    );
  }
}
