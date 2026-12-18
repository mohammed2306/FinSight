package com.finsight.ingestion;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.finsight.analytics.FinancialQuery;
import java.io.IOException;
import java.net.*;
import java.net.http.*;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.springframework.stereotype.Component;

@Component
public class NseProvider implements FinancialReportProvider {

  private static final DateTimeFormatter NSE_DATE =
    DateTimeFormatter.ofPattern("dd-MM-yyyy");
  private final ObjectMapper mapper;
  private final CookieManager cookieManager = new CookieManager();
  private final HttpClient nseClient = HttpClient.newBuilder()
    .cookieHandler(cookieManager)
    .connectTimeout(Duration.ofSeconds(15))
    .followRedirects(HttpClient.Redirect.NORMAL)
    .build();

  public NseProvider(ObjectMapper mapper) {
    this.mapper = mapper;
  }

  @Override
  public String code() {
    return "NSE";
  }

  @Override
  public String displayName() {
    return "NSE India";
  }

  private void warmCookies() throws IOException, InterruptedException {
    var req = HttpRequest.newBuilder(URI.create("https://www.nseindia.com/"))
      .timeout(Duration.ofSeconds(15))
      .header("User-Agent", HttpClientHelper.USER_AGENT)
      .header(
        "Accept",
        "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
      )
      .header("Accept-Language", "en-US,en;q=0.9")
      .GET()
      .build();
    nseClient.send(req, HttpResponse.BodyHandlers.discarding());
  }

  @Override
  public ProviderStatus checkAvailability() {
    try {
      warmCookies();
      var req = HttpRequest.newBuilder(
        URI.create(
          "https://www.nseindia.com/api/corporates-announcements?index=equities&symbol=TCS"
        )
      )
        .timeout(Duration.ofSeconds(15))
        .header("User-Agent", HttpClientHelper.USER_AGENT)
        .header("Accept", "application/json, text/plain, */*")
        .header("Referer", "https://www.nseindia.com/")
        .GET()
        .build();
      var res = nseClient.send(req, HttpResponse.BodyHandlers.ofByteArray());
      if (res.statusCode() == 200) {
        return new ProviderStatus(
          code(),
          displayName(),
          true,
          true,
          "OPEN",
          "Connected to NSE corporate announcements API"
        );
      }
      return new ProviderStatus(
        code(),
        displayName(),
        true,
        false,
        "WAF_HTTP_" + res.statusCode(),
        "NSE returned HTTP " + res.statusCode() + " (Akamai/WAF restriction)"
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
    warmCookies();
    String url =
      "https://www.nseindia.com/api/corporates-announcements?index=equities&symbol=" +
      URLEncoder.encode(company.symbol(), java.nio.charset.StandardCharsets.UTF_8) +
      "&from_date=" +
      from.format(NSE_DATE) +
      "&to_date=" +
      to.format(NSE_DATE);
    var req = HttpRequest.newBuilder(URI.create(url))
      .timeout(Duration.ofSeconds(25))
      .header("User-Agent", HttpClientHelper.USER_AGENT)
      .header("Accept", "application/json, text/plain, */*")
      .header("Referer", "https://www.nseindia.com/")
      .GET()
      .build();
    var res = nseClient.send(req, HttpResponse.BodyHandlers.ofByteArray());
    if (res.statusCode() != 200) {
      throw new IOException("NSE API returned HTTP " + res.statusCode());
    }
    JsonNode arr = mapper.readTree(res.body());
    if (!arr.isArray()) return List.of();
    List<DiscoveredFiling> out = new ArrayList<>();
    for (JsonNode row : arr) {
      String att = row.path("attchmntFile").asText("");
      if (att.isBlank() || !att.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
        continue;
      }
      String desc = row.path("desc").asText("NSE Filing");
      String lower = desc.toLowerCase(Locale.ROOT);
      if (
        !lower.contains("result") &&
        !lower.contains("financial") &&
        !lower.contains("annual report")
      ) continue;
      String fy = FinancialQuery.fy(desc);
      String quarter = FinancialQuery.quarter(desc);
      if (fy == null) fy = BseProvider.inferFy(to);
      if (quarter == null) quarter = BseProvider.inferQuarter(to);
      String type = lower.contains("annual report")
        ? "ANNUAL_REPORT"
        : lower.contains("half")
          ? "HALF_YEARLY"
          : "QUARTERLY_RESULT";
      out.add(
        new DiscoveredFiling(
          code(),
          row.path("seq_id").asText(att),
          desc,
          type,
          fy,
          quarter,
          null,
          att,
          "https://www.nseindia.com/"
        )
      );
      if (out.size() >= 5) break;
    }
    return out;
  }

  @Override
  public byte[] downloadPdf(DiscoveredFiling filing, CompanyConfig company)
    throws Exception {
    var res = HttpClientHelper.getWithRetry(
      filing.pdfUrl(),
      Map.of(
        "Accept",
        "application/pdf,*/*",
        "Referer",
        "https://www.nseindia.com/"
      ),
      null,
      2
    );
    if (res.statusCode() != 200) {
      throw new IOException(
        "NSE PDF download returned HTTP " + res.statusCode()
      );
    }
    HttpClientHelper.verifyPdfBytes(res.body(), filing.pdfUrl());
    return res.body();
  }
}
