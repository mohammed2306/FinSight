package com.finsight.ingestion;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.finsight.analytics.FinancialQuery;
import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.springframework.stereotype.Component;

@Component
public class BseProvider implements FinancialReportProvider {

  private static final DateTimeFormatter BSE_DATE =
    DateTimeFormatter.ofPattern("yyyyMMdd");
  private static final Map<String, String> HEADERS = Map.of(
    "Accept",
    "application/json, text/plain, */*",
    "Referer",
    "https://www.bseindia.com/",
    "Origin",
    "https://www.bseindia.com"
  );

  private final ObjectMapper mapper;

  public BseProvider(ObjectMapper mapper) {
    this.mapper = mapper;
  }

  @Override
  public String code() {
    return "BSE";
  }

  @Override
  public String displayName() {
    return "BSE India & Exchange Filings";
  }

  @Override
  public ProviderStatus checkAvailability() {
    try {
      LocalDate to = LocalDate.now();
      LocalDate from = to.minusDays(7);
      String url =
        "https://api.bseindia.com/BseIndiaAPI/api/AnnSubCategoryGetData/w?pageno=1&strCat=Result&strPrevDate=" +
        from.format(BSE_DATE) +
        "&strScrip=532540&strSearch=P&strToDate=" +
        to.format(BSE_DATE) +
        "&strType=C&subcategory=-1";
      var res = HttpClientHelper.getWithRetry(url, HEADERS, null, 1);
      if (res.statusCode() == 200) {
        return new ProviderStatus(
          code(),
          displayName(),
          true,
          true,
          "PUBLIC_FILINGS",
          "Connected to BSE corporate filings API"
        );
      }
      return new ProviderStatus(
        code(),
        displayName(),
        true,
        false,
        "HTTP_" + res.statusCode(),
        "BSE API returned HTTP " + res.statusCode()
      );
    } catch (Exception e) {
      return new ProviderStatus(
        code(),
        displayName(),
        true,
        false,
        "UNREACHABLE",
        e.getMessage()
      );
    }
  }

  @Override
  public List<DiscoveredFiling> discoverFilings(
    CompanyConfig company,
    LocalDate from,
    LocalDate to
  ) throws Exception {
    if (company.bseCode() == null || company.bseCode().isBlank()) {
      return List.of();
    }
    List<DiscoveredFiling> out = new ArrayList<>();
    Set<String> seen = new HashSet<>();
    for (String cat : List.of("Result", "-1")) {
      for (int page = 1; page <= 2; page++) {
        String url =
          "https://api.bseindia.com/BseIndiaAPI/api/AnnSubCategoryGetData/w?pageno=" +
          page +
          "&strCat=" +
          cat +
          "&strPrevDate=" +
          from.format(BSE_DATE) +
          "&strScrip=" +
          company.bseCode().trim() +
          "&strSearch=P&strToDate=" +
          to.format(BSE_DATE) +
          "&strType=C&subcategory=-1";
        var res = HttpClientHelper.getWithRetry(url, HEADERS, null, 2);
        if (res.statusCode() != 200) break;
        JsonNode root = mapper.readTree(res.body());
        JsonNode table = root.path("Table");
        if (!table.isArray() || table.isEmpty()) break;
        for (JsonNode row : table) {
          String attach = row.path("ATTACHMENTNAME").asText("");
          if (
            attach.isBlank() ||
            !attach.toLowerCase(Locale.ROOT).endsWith(".pdf")
          ) continue;
          String newsId = row.path("NEWSID").asText(attach);
          if (!seen.add(newsId)) continue;
          String subject = row.path("NEWSSUB").asText(
            row.path("HEADLINE").asText("BSE Filing")
          );
          String lowerSub = subject.toLowerCase(Locale.ROOT);
          if (
            "-1".equals(cat) &&
            !lowerSub.contains("result") &&
            !lowerSub.contains("annual report") &&
            !lowerSub.contains("financial")
          ) continue;
          String pdfUrl =
            "https://www.bseindia.com/xml-data/corpfiling/AttachLive/" + attach;
          LocalDate pubDate = parseBseDate(row.path("NEWS_DT").asText(""));
          String fy = FinancialQuery.fy(subject);
          String quarter = FinancialQuery.quarter(subject);
          if (fy == null && pubDate != null) fy = inferFy(pubDate);
          if (quarter == null && pubDate != null) quarter = inferQuarter(pubDate);
          String reportType = lowerSub.contains("annual report")
            ? "ANNUAL_REPORT"
            : lowerSub.contains("half")
              ? "HALF_YEARLY"
              : lowerSub.contains("result") || lowerSub.contains("quarter")
                ? "QUARTERLY_RESULT"
                : "OTHER";
          out.add(
            new DiscoveredFiling(
              code(),
              newsId,
              subject.length() > 450 ? subject.substring(0, 450) : subject,
              reportType,
              fy,
              quarter,
              pubDate,
              pdfUrl,
              "https://www.bseindia.com/"
            )
          );
          if (out.size() >= 6) return out;
        }
      }
      if (!out.isEmpty()) break;
    }
    return out;
  }

  @Override
  public byte[] downloadPdf(DiscoveredFiling filing, CompanyConfig company)
    throws Exception {
    Map<String, String> pdfHeaders = Map.of(
      "Accept",
      "application/pdf,*/*",
      "Referer",
      "https://www.bseindia.com/"
    );
    var res = HttpClientHelper.getWithRetry(
      filing.pdfUrl(),
      pdfHeaders,
      null,
      2
    );
    if (res.statusCode() == 404 && filing.pdfUrl().contains("/AttachLive/")) {
      String hisUrl = filing
        .pdfUrl()
        .replace("/AttachLive/", "/AttachHis/");
      res = HttpClientHelper.getWithRetry(hisUrl, pdfHeaders, null, 1);
    }
    if (res.statusCode() != 200) {
      throw new IOException(
        "BSE PDF download returned HTTP " + res.statusCode()
      );
    }
    HttpClientHelper.verifyPdfBytes(res.body(), filing.pdfUrl());
    return res.body();
  }

  static LocalDate parseBseDate(String raw) {
    if (raw == null || raw.length() < 10) return null;
    try {
      return LocalDate.parse(raw.substring(0, 10));
    } catch (Exception e) {
      return null;
    }
  }

  public static String inferFy(LocalDate d) {
    int year = d.getYear();
    int startYear = d.getMonthValue() <= 3 ? year - 1 : year;
    return (
      "FY" +
      startYear +
      "-" +
      String.format(Locale.ROOT, "%02d", (startYear + 1) % 100)
    );
  }

  public static String inferQuarter(LocalDate d) {
    int m = d.getMonthValue();
    if (m >= 4 && m <= 6) return "Q4";
    if (m >= 7 && m <= 9) return "Q1";
    if (m >= 10 && m <= 12) return "Q2";
    return "Q3";
  }
}
