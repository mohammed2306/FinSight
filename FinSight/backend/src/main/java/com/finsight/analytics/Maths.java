package com.finsight.analytics;

import java.math.*;
import java.util.*;

public class Maths {

  public static BigDecimal rupees(BigDecimal n, String unit) {
    if (n == null || unit == null) return null;
    return switch (unit) {
      case "CRORE" -> n.movePointRight(7);
      case "MILLION" -> n.movePointRight(6);
      case "LAKH" -> n.movePointRight(5);
      case "RUPEE" -> n;
      default -> null;
    };
  }

  public static Optional<BigDecimal> percent(
    BigDecimal now,
    BigDecimal base,
    boolean growth
  ) {
    if (
      now == null || base == null || base.signum() == 0
    ) return Optional.empty();
    return Optional.of(
      (growth ? now.subtract(base) : now)
        .movePointRight(2)
        .divide(growth ? base.abs() : base, 2, RoundingMode.HALF_UP)
    );
  }
}
