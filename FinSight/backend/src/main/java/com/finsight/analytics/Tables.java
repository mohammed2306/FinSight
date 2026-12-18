package com.finsight.analytics;

import com.finsight.dsa.Words;
import com.finsight.processing.DocumentProcessor.*;
import java.math.*;
import java.time.*;
import java.time.format.*;
import java.util.*;
import java.util.regex.*;
import org.springframework.stereotype.Component;

@Component
public class Tables implements MetricExtractor {

  static final Pattern HEADER = Pattern.compile(
    "(?:quarter|three months|half year|year)\\s+ended\\s+(\\d{2}[./-]\\d{2}[./-]20\\d\\d)"
  );
  static final Pattern NUMBER = Pattern.compile(
    "(?:-?\\d[\\d,]*(?:\\.\\d+)?|\\(\\d[\\d,]*(?:\\.\\d+)?\\)|[-–—])"
  );

  public static BigDecimal number(String raw) {
    if (raw.matches("[-–—]")) return null;
    if (!NUMBER.matcher(raw).matches()) throw new IllegalArgumentException(
      "Ambiguous amount"
    );
    return new BigDecimal(
      raw.replace(",", "").replace("(", "-").replace(")", "")
    );
  }

  // Single pass through lines; fixed label dictionary. O(text + accepted cells) space/time.
  public List<MetricCandidate> extract(
    List<PageText> pages,
    FilingContext ctx
  ) {
    List<MetricCandidate> result = new ArrayList<>();
    for (PageText page : pages) {
      String text = page.text().toLowerCase(Locale.ROOT);
      if (
        !text.matches(
          "(?s).*(financial results|balance sheet|statement of profit and loss|income statement).*"
        )
      ) continue;
      String basis = null,
        unit = null,
        heading = "";
      List<LocalDate> ends = new ArrayList<>();
      for (String line : page.text().split("\\R")) {
        String row = line
          .toLowerCase(Locale.ROOT)
          .strip()
          .replaceAll("\\s+", " ");
        boolean stand = row.contains("standalone"),
          cons = row.contains("consolidated");
        if (stand || cons) {
          basis = stand == cons ? null : stand ? "STANDALONE" : "CONSOLIDATED";
          ends.clear();
          unit = null;
        }
        if (row.matches(".*(₹|rs\\.?|inr).*")) {
          unit = row.contains("crore")
            ? "CRORE"
            : row.contains("lakh")
              ? "LAKH"
              : row.contains("million")
                ? "MILLION"
                : null;
        }
        if (row.contains("ended")) {
          var m = HEADER.matcher(row);
          List<LocalDate> foundDates = new ArrayList<>();
          while (m.find()) {
            try {
              var date = LocalDate.parse(
                m.group(1).replace('/', '.').replace('-', '.'),
                DateTimeFormatter.ofPattern("dd.MM.uuuu").withResolverStyle(
                  ResolverStyle.STRICT
                )
              );
              if (
                date.getMonthValue() % 3 == 0 &&
                date.lengthOfMonth() == date.getDayOfMonth()
              ) {
                foundDates.add(date);
              }
            } catch (DateTimeException ex) {
              org.slf4j.LoggerFactory.getLogger(Tables.class).warn(
                "Invalid column date"
              );
            }
          }
          if (!foundDates.isEmpty()) {
            ends.clear();
            ends.addAll(foundDates);
            heading = line;
            if (basis == null) basis = "CONSOLIDATED";
          }
          continue;
        }
        if (
          ends.isEmpty() ||
          basis == null ||
          unit == null ||
          new HashSet<>(ends).size() != ends.size()
        ) continue;
        String[] columns = row.replace('|', ' ').trim().split("\\s+");
        int cut = columns.length - ends.size();
        if (cut < 1) continue;
        String rawLabel = String.join(" ", Arrays.copyOf(columns, cut))
          .replaceFirst("^(?:[ivx]+|[a-z]|\\d+)[.)]\\s*", "")
          .trim();
        String code = Words.concepts.get(rawLabel);
        if (code == null) {
          code = Words.concepts
            .entrySet()
            .stream()
            .filter(e -> rawLabel.startsWith(e.getKey()))
            .max(Comparator.comparingInt(e -> e.getKey().length()))
            .map(Map.Entry::getValue)
            .orElse(null);
        }
        if (
          code == null ||
          (code.equals("@EPS") &&
            !text.matches("(?s).*per share (?:in )?(?:rs|₹|inr).*"))
        ) continue;
        if (
          Arrays.stream(columns, cut, columns.length).anyMatch(
            c -> !NUMBER.matcher(c).matches()
          )
        ) continue;
        for (int i = 0; i < ends.size(); i++) {
          var value = number(columns[cut + i]);
          if (
            value == null ||
            value.scale() > 4 ||
            value.precision() - value.scale() > 20
          ) continue;
          LocalDate end = ends.get(i);
          int year = end.getYear() - (end.getMonthValue() == 3 ? 1 : 0);
          String fy =
            "FY" +
            year +
            "-" +
            String.format(Locale.ROOT, "%02d", (year + 1) % 100);
          String quarter = "Q" + (((end.getMonthValue() / 3 + 2) % 4) + 1);
          result.add(
            new MetricCandidate(
              code.substring(1),
              value,
              code.equals("@EPS") ? "RUPEE" : unit,
              basis,
              page.number(),
              heading + "\n" + line,
              end,
              fy,
              quarter
            )
          );
        }
      }
    }
    return result;
  }
}
