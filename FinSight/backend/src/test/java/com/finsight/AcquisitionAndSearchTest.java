package com.finsight;

import static org.junit.jupiter.api.Assertions.*;

import com.finsight.analytics.*;
import com.finsight.ingestion.HttpClientHelper;
import com.finsight.processing.DocumentProcessor.*;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.Test;

class AcquisitionAndSearchTest {

  @Test
  void indianFyAndReportTypeParsing() {
    assertEquals("FY2025-26", FinancialQuery.fy("TCS revenue FY 2026"));
    assertEquals("FY2024-25", FinancialQuery.fy("Reliance net profit FY2025"));
    assertEquals("ANNUAL_REPORT", FinancialQuery.reportType("Wipro annual report"));
    assertEquals(
      "QUARTERLY_RESULT",
      FinancialQuery.reportType("HDFC Bank quarterly results")
    );

    var companies = List.<Map<String, Object>>of(
      Map.of("name", "Tata Consultancy Services", "symbol", "TCS", "aliases", "TCS"),
      Map.of("name", "Wipro", "symbol", "WIPRO", "aliases", "Wipro")
    );

    var q1 = FinancialQuery.parse("TCS revenue FY 2026", companies);
    assertNotNull(q1);
    assertEquals(List.of("TCS"), q1.companies());
    assertEquals("REVENUE", q1.metric());
    assertEquals("FY2025-26", q1.fy());

    var q2 = FinancialQuery.parse("Wipro annual report", companies);
    assertNotNull(q2);
    assertEquals(List.of("WIPRO"), q2.companies());
    assertNull(q2.metric());
  }

  @Test
  void summaryGenerationUsesActualContent() {
    var ctx = new FilingContext(2L, "FY2025-26", "Q4", "QUARTERLY_RESULT");
    var res = new ProcessingResult(
      "TCS Q4 FY26 Results",
      List.of(
        new PageText(
          1,
          "Tata Consultancy Services Consolidated Financial Results Revenue from operations 64000 crore Net profit 12000 crore"
        )
      ),
      null
    );
    var metrics = List.of(
      new MetricExtractor.MetricCandidate(
        "REVENUE",
        new BigDecimal("64000"),
        "CRORE",
        "CONSOLIDATED",
        1,
        "Revenue 64000",
        LocalDate.of(2026, 3, 31),
        "FY2025-26",
        "Q4"
      )
    );
    String summary = SummaryGenerator.generate(
      "Tata Consultancy Services",
      "TCS",
      ctx,
      res,
      metrics
    );
    assertTrue(summary.contains("Tata Consultancy Services"));
    assertTrue(summary.contains("FY2025-26"));
    assertTrue(summary.contains("64000 CRORE"));
  }

  @Test
  void ssrfAndDomainValidation() throws Exception {
    HttpClientHelper.validateSafeUrl(
      "https://api.bseindia.com/BseIndiaAPI/api/test",
      null
    );
    HttpClientHelper.validateSafeUrl(
      "https://www.tcs.com/content/dam/tcs/pdf/results.pdf",
      "https://www.tcs.com/investor-relations"
    );
    assertThrows(
      IOException.class,
      () ->
        HttpClientHelper.validateSafeUrl(
          "http://127.0.0.1:8080/api/v1/health",
          null
        )
    );
    assertThrows(
      IOException.class,
      () ->
        HttpClientHelper.validateSafeUrl(
          "https://untrusted.example.org/report.pdf",
          "https://www.tcs.com/investor-relations"
        )
    );
  }
}
