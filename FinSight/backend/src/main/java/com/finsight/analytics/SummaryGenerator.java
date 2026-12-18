package com.finsight.analytics;

import com.finsight.analytics.MetricExtractor.MetricCandidate;
import com.finsight.processing.DocumentProcessor.*;
import java.util.*;

public final class SummaryGenerator {

  private SummaryGenerator() {}

  public static String generate(
    String companyName,
    String symbol,
    FilingContext ctx,
    ProcessingResult result,
    List<MetricCandidate> metrics
  ) {
    String who = companyName != null
      ? companyName + (symbol != null ? " (" + symbol + ")" : "")
      : (symbol != null ? symbol : "Unassigned company");
    String typeLabel = ctx == null || ctx.type() == null
      ? "financial document"
      : ctx.type().replace('_', ' ').toLowerCase(Locale.ROOT);
    String period = ctx == null
      ? ""
      : String.join(
          " ",
          Arrays.stream(new String[] { ctx.quarter(), ctx.fy() })
            .filter(s -> s != null && !s.isBlank())
            .toList()
        );

    int totalChars = result
      .pages()
      .stream()
      .mapToInt(p -> p.text() == null ? 0 : p.text().strip().length())
      .sum();
    if (totalChars < 40) {
      return (
        who +
        " — " +
        typeLabel +
        (period.isBlank() ? "" : " (" + period + ")") +
        ". " +
        result.pages().size() +
        " page(s). Text extraction is unavailable or incomplete" +
        (result.reason() != null ? " (" + result.reason() + ")." : ".")
      );
    }

    String allText = result
      .pages()
      .stream()
      .limit(10)
      .map(PageText::text)
      .reduce("", (a, b) -> a + " " + b)
      .toLowerCase(Locale.ROOT);

    List<String> topics = new ArrayList<>();
    Map<String, String> topicKeywords = new LinkedHashMap<>();
    topicKeywords.put("revenue", "revenue");
    topicKeywords.put("total income", "total income");
    topicKeywords.put("profit", "profitability");
    topicKeywords.put("ebitda", "EBITDA");
    topicKeywords.put("expenses", "expenses");
    topicKeywords.put("assets", "balance sheet assets");
    topicKeywords.put("borrowings", "borrowings/debt");
    topicKeywords.put("cash flow", "cash flows");
    topicKeywords.put("earnings per share", "earnings per share");
    for (var e : topicKeywords.entrySet()) {
      if (allText.contains(e.getKey()) && !topics.contains(e.getValue())) {
        topics.add(e.getValue());
      }
    }

    StringBuilder sb = new StringBuilder();
    sb
      .append(who)
      .append(" — ")
      .append(typeLabel)
      .append(period.isBlank() ? "" : " for " + period)
      .append(" (")
      .append(result.pages().size())
      .append(" pages).");

    if (!topics.isEmpty()) {
      sb
        .append(" Covers ")
        .append(String.join(", ", topics.stream().limit(6).toList()))
        .append(".");
    }

    if (metrics != null && !metrics.isEmpty()) {
      List<String> highlights = new ArrayList<>();
      Set<String> seenCodes = new HashSet<>();
      for (var m : metrics) {
        if (seenCodes.add(m.code()) && highlights.size() < 3) {
          highlights.add(
            m.code().replace('_', ' ') +
              ": " +
              m.value() +
              " " +
              m.unit() +
              " (p. " +
              m.page() +
              ")"
          );
        }
      }
      if (!highlights.isEmpty()) {
        sb
          .append(" Extracted figures: ")
          .append(String.join("; ", highlights))
          .append(".");
      }
    }
    return sb.toString();
  }
}
