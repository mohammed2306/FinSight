package com.finsight.ingestion;

import java.time.LocalDate;
import java.util.List;

public interface FinancialReportProvider {
  record CompanyConfig(
    long id,
    String symbol,
    String name,
    String bseCode,
    String irUrl,
    String aliases
  ) {}

  record DiscoveredFiling(
    String providerCode,
    String providerDocumentId,
    String title,
    String reportType,
    String fiscalYear,
    String quarter,
    LocalDate publicationDate,
    String pdfUrl,
    String sourcePageUrl
  ) {}

  record ProviderStatus(
    String code,
    String displayName,
    boolean configured,
    boolean available,
    String authStatus,
    String message
  ) {}

  String code();
  String displayName();
  ProviderStatus checkAvailability();
  List<DiscoveredFiling> discoverFilings(
    CompanyConfig company,
    LocalDate from,
    LocalDate to
  ) throws Exception;
  byte[] downloadPdf(DiscoveredFiling filing, CompanyConfig company)
    throws Exception;
}
