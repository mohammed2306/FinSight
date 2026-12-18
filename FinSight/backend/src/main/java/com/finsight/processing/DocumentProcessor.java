package com.finsight.processing;

import java.nio.file.Path;
import java.util.*;

public interface DocumentProcessor {
  record FilingContext(Long company, String fy, String quarter, String type) {}

  record PageText(int number, String text) {}

  record ProcessingResult(String title, List<PageText> pages, String reason) {}

  ProcessingResult process(
    Path file,
    FilingContext ctx
  ) throws java.io.IOException;
}
