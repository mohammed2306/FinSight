package com.finsight.ingestion;

import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class LicensedApiProvider implements FinancialReportProvider {

  @Override
  public String code() {
    return "LICENSED_API";
  }

  @Override
  public String displayName() {
    return "Licensed Financial API";
  }

  @Override
  public ProviderStatus checkAvailability() {
    String url = System.getenv("LICENSED_API_URL");
    String key = System.getenv("LICENSED_API_KEY");
    if (url == null || url.isBlank() || key == null || key.isBlank()) {
      return new ProviderStatus(
        code(),
        displayName(),
        false,
        false,
        "MISSING_CREDENTIALS",
        "Not configured — set LICENSED_API_URL and LICENSED_API_KEY environment variables"
      );
    }
    return new ProviderStatus(
      code(),
      displayName(),
      true,
      false,
      "UNVERIFIED",
      "Credentials provided; endpoint schema not verified"
    );
  }

  @Override
  public List<DiscoveredFiling> discoverFilings(
    CompanyConfig company,
    LocalDate from,
    LocalDate to
  ) {
    throw new UnsupportedOperationException(
      "Missing LICENSED_API_URL and LICENSED_API_KEY environment variables"
    );
  }

  @Override
  public byte[] downloadPdf(DiscoveredFiling filing, CompanyConfig company) {
    throw new UnsupportedOperationException("Licensed API not configured");
  }
}
