package com.finsight.dsa;

import java.util.*;

public interface SearchEngine {
  record Page(
    long doc,
    long version,
    int number,
    boolean active,
    String symbol,
    String fy,
    String quarter,
    String type
  ) implements Comparable<Page> {
    public int compareTo(Page b) {
      int c = Long.compare(doc, b.doc);
      if (c == 0) c = Long.compare(version, b.version);
      return c == 0 ? Integer.compare(number, b.number) : c;
    }
  }

  record PostingEntry(Page page, int[] positions) {
    int tf() {
      return positions.length;
    }
  }

  record Query(
    String q,
    String company,
    String fy,
    String quarter,
    String type,
    boolean includeOld
  ) {}

  record Hit(
    Page page,
    double score,
    String before,
    String match,
    String after
  ) {}

  record SearchResult(int total, List<Hit> hits) {}

  void indexDocument(
    Page page,
    String text,
    Map<String, List<Integer>> positions
  );
  void removeDocument(long version);
  SearchResult search(Query query, int k);
}
