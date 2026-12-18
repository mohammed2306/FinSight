package com.finsight.ingestion;

import java.io.*;
import java.nio.file.*;
import java.util.*;

public interface IngestionSource {
  record DiscoveredFile(Path file) {}

  record ScanRequest(Path root) {}

  String name();
  boolean isAvailable();
  List<DiscoveredFile> discover(ScanRequest r) throws IOException;

  class InboxSource implements IngestionSource {

    public String name() {
      return "INBOX";
    }

    public boolean isAvailable() {
      return true;
    }

    public List<DiscoveredFile> discover(ScanRequest r) throws IOException {
      try (var s = Files.walk(r.root())) {
        return s
          .filter(p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS))
          .sorted()
          .map(DiscoveredFile::new)
          .toList();
      }
    }
  }

  class ManualUploadSource extends InboxSource {

    public String name() {
      return "UPLOAD";
    }

    public List<DiscoveredFile> discover(ScanRequest r) {
      return List.of(new DiscoveredFile(r.root()));
    }
  }

  class NseAdapter implements IngestionSource {

    public String name() {
      return "NSE";
    }

    public boolean isAvailable() {
      return false;
    }

    public List<DiscoveredFile> discover(ScanRequest r) {
      throw new UnsupportedOperationException(
        "UNAVAILABLE: permitted download not established"
      );
    }
  }

  class MockSource extends NseAdapter {

    public String name() {
      return "DEMO";
    }
  }
}
