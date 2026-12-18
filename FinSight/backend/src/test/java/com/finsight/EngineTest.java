package com.finsight;

import static org.junit.jupiter.api.Assertions.*;

import com.finsight.dsa.*;
import com.finsight.dsa.SearchEngine.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;

class EngineTest {

  Engine e = new Engine();

  void add(int i, String t) {
    e.indexDocument(new Page(i, i, 1, true, "", "", "", ""), t, Words.index(t));
  }

  SearchResult find(String q) {
    return e.search(new Query(q, null, null, null, null, false), 10);
  }

  @Test
  void tokens() {
    assertTrue(Words.index("").isEmpty());
    assertTrue(
      Words.index("₹1,23,456.78 12.5% short-term")
        .keySet()
        .containsAll(
          List.of("123456.78", "12.5%", "short", "term", "short-term")
        )
    );
  }

  @Test
  void booleanSearch() {
    add(1, "net profit cash flow operating debt");
    add(2, "cash and flow short-term debt");
    add(3, "revenue operating profit");
    add(4, "income");
    assertEquals(1, find("PAT").total());
    assertEquals(1, find("\"cash flow\" AND operating").total());
    assertEquals(1, find("debt NOT short-term").total());
    assertEquals(
      1,
      find("(revenue OR income) AND \"operating profit\"").total()
    );
    assertEquals(2, find("income OR revenue AND operating").total());
    assertEquals(1, find("\"cash and flow\"").total());
    assertEquals(Math.log(2), find("PAT").hits().get(0).score(), 1e-7);
    assertEquals(List.of("operating"), e.suggest("oper"));
    for (String q : List.of("(", "a AND", "debt OR", "\"flow", "()", "debt)"))
      assertThrows(IllegalArgumentException.class, () -> find(q));
  }

  @Test
  void heap() {
    List<Integer> actual = new ArrayList<>();
    for (int i = 1; i < 60; i++) {
      add(i, "asset ".repeat(i));
      actual.add(i);
    }
    assertEquals(
      actual.stream().sorted(Comparator.reverseOrder()).limit(10).toList(),
      find("asset")
        .hits()
        .stream()
        .map(h -> (int) h.page().doc())
        .toList()
    );
  }

  @Test
  void concurrent() throws Exception {
    add(1, "cash flow");
    var pool = Executors.newFixedThreadPool(3);
    try {
      var f = pool.submit(() -> {
        for (int i = 2; i < 100; i++) add(i, "cash flow");
      });
      for (int i = 0; i < 100; i++) assertEquals(
        0,
        find("cash NOT flow").total()
      );
      f.get();
      assertEquals(99, find("cash").total());
    } finally {
      pool.shutdown();
    }
  }

  @Test
  void syntheticBenchmark() {
    List<String> texts = new ArrayList<>();
    for (int i = 1; i <= 1000; i++) {
      String t =
        "TEST quarterly report " + i + (i % 5 == 0 ? " cash flow" : " assets");
      texts.add(t);
    }
    for (int n : List.of(100, 500, 1000)) {
      e = new Engine();
      long t = System.nanoTime();
      for (int j = 0; j < n; j++) add(j, texts.get(j));
      System.out.print("BENCH " + n + " " + (System.nanoTime() - t) / 1000);
      for (String q : List.of(
        "cash",
        "cash AND flow",
        "cash OR assets",
        "\"cash flow\"",
        "linear"
      )) {
        long[] times = new long[31];
        for (int j = 0; j < times.length; j++) {
          t = System.nanoTime();
          int hits = q.equals("linear")
            ? (int) texts
                .subList(0, n)
                .stream()
                .filter(x -> x.contains("cash"))
                .count()
            : find(q).total();
          times[j] = (System.nanoTime() - t) / 1000;
          assertTrue(hits > 0);
        }
        Arrays.sort(times);
        System.out.print(" " + times[15]);
      }
      System.out.println();
    }
  }
}
