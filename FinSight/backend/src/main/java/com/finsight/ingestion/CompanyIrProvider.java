package com.finsight.ingestion;

import com.finsight.analytics.FinancialQuery;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.*;
import org.springframework.stereotype.Component;

@Component
public class CompanyIrProvider implements FinancialReportProvider {

  private static final Pattern LINK_PATTERN = Pattern.compile(
    "(?is)<a\\s+[^>]*href\\s*=\\s*[\"']([^\"']+\\.pdf(?:\\?[^\"']*)?)[\"'][^>]*>(.*?)</a>"
  );

  private static final Pattern COMPACT_FY_Q = Pattern.compile(
    "(?i)(?:q([1-4])|h([12])|9m)?\\s*[-_]?\\s*fy\\s*(\\d{2,4})(?:\\s*[-/]\\s*(\\d{2}))?"
  );

  private static final Pattern MONTH_YEAR = Pattern.compile(
    "(?i)\\b(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|jun(?:e)?|jul(?:y)?|aug(?:ust)?|sep(?:tember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)[\\s\\-_]*(202[4-7])\\b"
  );

  @Override
  public String code() {
    return "COMPANY_IR";
  }

  @Override
  public String displayName() {
    return "Official Company IR";
  }

  @Override
  public ProviderStatus checkAvailability() {
    return new ProviderStatus(
      code(),
      displayName(),
      true,
      true,
      "PUBLIC",
      "Configured per company via companies.ir_url"
    );
  }

  @Override
  public List<DiscoveredFiling> discoverFilings(
    CompanyConfig company,
    LocalDate from,
    LocalDate to
  ) throws Exception {
    if (company.irUrl() == null || company.irUrl().isBlank()) {
      return List.of();
    }
    var res = HttpClientHelper.getWithRetry(
      company.irUrl(),
      Map.of(
        "Accept",
        "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
      ),
      company.irUrl(),
      1
    );
    if (res.statusCode() != 200) {
      throw new IOException(
        "Company IR page returned HTTP " + res.statusCode()
      );
    }
    String html = new String(res.body(), StandardCharsets.UTF_8);
    URI baseUri = URI.create(company.irUrl());
    Matcher m = LINK_PATTERN.matcher(html);
    List<DiscoveredFiling> out = new ArrayList<>();
    Set<String> seen = new HashSet<>();
    while (m.find() && out.size() < 30) {
      String href = m.group(1).trim();
      String label = m
        .group(2)
        .replaceAll("<[^>]+>", " ")
        .replaceAll("\\s+", " ")
        .trim();
      String combined = (label + " " + href).toLowerCase(Locale.ROOT);
      if (
        !combined.contains("result") &&
        !combined.contains("annual") &&
        !combined.contains("financial") &&
        !combined.contains("quarter") &&
        !combined.contains("press") &&
        !combined.contains("presentation") &&
        !combined.contains("statement") &&
        !combined.contains("q1") &&
        !combined.contains("q2") &&
        !combined.contains("q3") &&
        !combined.contains("q4") &&
        !combined.contains("fy")
      ) continue;
      URI resolved;
      try {
        resolved = baseUri.resolve(href);
      } catch (IllegalArgumentException e) {
        continue;
      }
      String pdfUrl = resolved.toString();
      if (!seen.add(pdfUrl)) continue;

      String textForPeriod = label + " " + href.replace('/', ' ').replace('_', ' ').replace('-', ' ');
      String fy = detectFy(textForPeriod);
      String q = detectQuarter(textForPeriod);

      String type = combined.contains("annual")
        ? "ANNUAL_REPORT"
        : combined.contains("presentation") || combined.contains("deck")
          ? "INVESTOR_PRESENTATION"
          : combined.contains("press") || combined.contains("release")
            ? "PRESS_RELEASE"
            : combined.contains("half") || combined.contains("h1")
              ? "HALF_YEARLY"
              : "QUARTERLY_RESULT";

      String title = label.isBlank()
        ? company.symbol() + " " + type.replace('_', ' ')
        : label;
      out.add(
        new DiscoveredFiling(
          code(),
          Integer.toHexString(pdfUrl.hashCode()),
          title.length() > 450 ? title.substring(0, 450) : title,
          type,
          fy,
          q,
          null,
          pdfUrl,
          company.irUrl()
        )
      );
    }
    return out;
  }

  public static String detectFy(String text) {
    String standard = FinancialQuery.fy(text);
    if (standard != null) return standard;

    Matcher cm = COMPACT_FY_Q.matcher(text);
    if (cm.find()) {
      String yr = cm.group(3);
      String yr2 = cm.group(4);
      if (yr2 != null && yr.length() == 2) {
        int y1 = 2000 + Integer.parseInt(yr);
        return "FY" + y1 + "-" + yr2;
      }
      int endYear = yr.length() == 2
        ? 2000 + Integer.parseInt(yr)
        : Integer.parseInt(yr);
      if (endYear >= 2020 && endYear <= 2030) {
        int startYear = endYear - 1;
        return (
          "FY" +
          startYear +
          "-" +
          String.format(Locale.ROOT, "%02d", endYear % 100)
        );
      }
    }

    Matcher mm = MONTH_YEAR.matcher(text);
    if (mm.find()) {
      String mon = mm.group(1).toLowerCase(Locale.ROOT).substring(0, 3);
      int calYear = Integer.parseInt(mm.group(2));
      int startYear = Set.of("jan", "feb", "mar").contains(mon)
        ? calYear - 1
        : calYear;
      return (
        "FY" +
        startYear +
        "-" +
        String.format(Locale.ROOT, "%02d", (startYear + 1) % 100)
      );
    }
    return null;
  }

  public static String detectQuarter(String text) {
    String q = FinancialQuery.quarter(text);
    if (q != null) return q;
    String lower = text.toLowerCase(Locale.ROOT);
    if (lower.contains("h1") || lower.contains("half year")) return "Q2";
    if (lower.contains("9m") || lower.contains("nine month")) return "Q3";
    Matcher mm = MONTH_YEAR.matcher(text);
    if (mm.find()) {
      String mon = mm.group(1).toLowerCase(Locale.ROOT).substring(0, 3);
      return switch (mon) {
        case "apr", "may", "jun" -> "Q1";
        case "jul", "aug", "sep" -> "Q2";
        case "oct", "nov", "dec" -> "Q3";
        default -> "Q4";
      };
    }
    return null;
  }

  @Override
  public byte[] downloadPdf(DiscoveredFiling filing, CompanyConfig company)
    throws Exception {
    var res = HttpClientHelper.getWithRetry(
      filing.pdfUrl(),
      Map.of("Accept", "application/pdf,*/*", "Referer", company.irUrl()),
      company.irUrl(),
      1
    );
    if (res.statusCode() != 200) {
      throw new IOException(
        "IR PDF download returned HTTP " + res.statusCode()
      );
    }
    HttpClientHelper.verifyPdfBytes(res.body(), filing.pdfUrl());
    return res.body();
  }
}
