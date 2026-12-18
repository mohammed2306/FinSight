package com.finsight.analytics;

import com.finsight.dsa.Words;
import java.util.*;
import java.util.regex.*;

public record FinancialQuery(
  List<String> companies,
  String metric,
  String fy,
  String quarter,
  String operation
) {
  public static boolean contains(String text, String term) {
    return (
      !term.isBlank() &&
      Pattern.compile(
        "(?iu)(?<![\\p{L}\\d])" +
          Pattern.quote(term.strip()) +
          "(?![\\p{L}\\d])"
      )
        .matcher(text)
        .find()
    );
  }

  public static List<String> companies(
    String text,
    List<Map<String, Object>> rows
  ) {
    return rows
      .stream()
      .filter(
        c ->
          contains(text, c.get("name").toString()) ||
          contains(text, c.get("symbol").toString()) ||
          Arrays.stream(
            Objects.toString(c.get("aliases"), "").split(",")
          ).anyMatch(a -> contains(text, a))
      )
      .map(c -> c.get("symbol").toString())
      .distinct()
      .toList();
  }

  public static String fy(String text) {
    var m = Pattern.compile("(?i)\\b(?:FY\\s*)?(20\\d{2})-(\\d{2})\\b").matcher(
      text
    );
    if (
      m.find() &&
      (Integer.parseInt(m.group(1)) + 1) % 100 == Integer.parseInt(m.group(2))
    ) return "FY" + m.group(1) + "-" + m.group(2);
    m = Pattern.compile("(?i)\\bFY\\s*(20\\d{2})\\b").matcher(text);
    if (m.find()) {
      int endYear = Integer.parseInt(m.group(1));
      int startYear = endYear - 1;
      return (
        "FY" +
        startYear +
        "-" +
        String.format(Locale.ROOT, "%02d", endYear % 100)
      );
    }
    m = Pattern.compile("(?i)\\bFY\\s*(\\d\\d)\\b").matcher(text);
    return m.find()
      ? "FY" + (1999 + Integer.parseInt(m.group(1))) + "-" + m.group(1)
      : null;
  }

  public static String reportType(String text) {
    String lower = text.toLowerCase(Locale.ROOT);
    if (lower.contains("annual report")) return "ANNUAL_REPORT";
    if (lower.contains("half yearly") || lower.contains("half-yearly"))
      return "HALF_YEARLY";
    if (
      lower.contains("quarterly result") ||
      lower.contains("quarterly financial") ||
      lower.contains("financial result")
    ) return "QUARTERLY_RESULT";
    return null;
  }

  public static String quarter(String text) {
    var m = Pattern.compile("(?i)\\bQ[1-4]\\b").matcher(text);
    return m.find() ? m.group().toUpperCase() : null;
  }

  public static FinancialQuery parse(
    String text,
    List<Map<String, Object>> rows
  ) {
    if (text.matches("(?s).*(?:[()\"]|\\b(?:AND|OR|NOT)\\b).*")) return null;
    var list = companies(text, rows);
    if (list.isEmpty()) return null;
    String key = Words.concepts
      .keySet()
      .stream()
      .filter(k -> contains(text, k))
      .max(Comparator.comparingInt(String::length))
      .orElse(null);
    String rType = reportType(text);
    if (key == null && rType == null && fy(text) == null && quarter(text) == null)
      return null;
    String op = contains(text, "growth")
      ? "GROWTH"
      : contains(text, "trend")
        ? "TREND"
        : list.size() > 1 || contains(text, "compare") || contains(text, "vs")
          ? "COMPARE"
          : "RETRIEVE";
    return new FinancialQuery(
      list,
      key == null ? null : Words.concepts.get(key).substring(1),
      fy(text),
      quarter(text),
      op
    );
  }
}
