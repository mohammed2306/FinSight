package com.finsight.analytics;

import com.finsight.processing.DocumentProcessor.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

public interface MetricExtractor {
  record MetricCandidate(
    String code,
    BigDecimal value,
    String unit,
    String basis,
    int page,
    String line,
    LocalDate end,
    String fy,
    String quarter
  ) {}

  List<MetricCandidate> extract(List<PageText> pages, FilingContext context);
}
