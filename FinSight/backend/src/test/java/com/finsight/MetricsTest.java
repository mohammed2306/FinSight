package com.finsight;

import static org.junit.jupiter.api.Assertions.*;

import com.finsight.analytics.*;
import com.finsight.processing.DocumentProcessor.PageText;
import java.math.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class MetricsTest {

  @Test
  void math() {
    assertEquals(
      new BigDecimal("150.00"),
      Maths.percent(BigDecimal.ONE, new BigDecimal("-2"), true).orElseThrow()
    );
    assertTrue(Maths.percent(BigDecimal.ONE, BigDecimal.ZERO, true).isEmpty());
    assertTrue(Maths.percent(null, BigDecimal.ONE, false).isEmpty());
    assertEquals(
      new BigDecimal("10000000"),
      Maths.rupees(BigDecimal.ONE, "CRORE")
    );
    assertEquals(
      new BigDecimal("50.00"),
      Maths.percent(BigDecimal.ONE, new BigDecimal("2"), false).orElseThrow()
    );
  }

  @Test
  void rows() {
    String text =
      "TEST Consolidated Financial Results\nRs. in crore\nQuarter ended 30.09.2026 | Quarter ended 30.06.2026\nRevenue 1,23,456.78 -\nNet profit (1,234) 230";
    var t = new Tables();
    var matches = t.extract(List.of(new PageText(2, text)), null);
    assertEquals(3, matches.size());
    assertEquals(new BigDecimal("-1234"), matches.get(1).value());
    assertEquals("Q2", matches.get(0).quarter());
    assertEquals("FY2026-27", matches.get(0).fy());
    assertEquals(
      0,
      t
        .extract(List.of(new PageText(1, text.replace("crore", ""))), null)
        .size()
    );
  }

  @Test
  void parsed() {
    var p = FinancialQuery.parse(
      "Show TEST revenue in Q2 FY27",
      List.of(Map.of("name", "Example", "symbol", "TEST"))
    );
    assertEquals("REVENUE", p.metric());
    assertEquals("FY2026-27", p.fy());
    assertEquals("Q2", p.quarter());
  }
}
