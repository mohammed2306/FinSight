package com.finsight.dsa;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

public class Words {

  static String resource(String path) {
    try (var is = Words.class.getResourceAsStream("/" + path)) {
      return new String(is.readAllBytes(), StandardCharsets.UTF_8).strip();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  public static final Set<String> STOP = Set.of(
    resource("stopwords.txt").split("\\s+")
  );
  public static final Map<String, String> concepts = new LinkedHashMap<>();

  static {
    resource("concepts.txt")
      .lines()
      .forEach(line -> {
        var pair = line.split("=");
        for (String key : pair[1].split("\\|"))
          concepts.put(key, "@" + pair[0]);
      });
  }

  static final Pattern TOKEN = Pattern.compile(
    "[0-9]+(?:,[0-9]+)*(?:\\.[0-9]+)?%?|[\\p{L}\\d]+(?:[-‐‑][\\p{L}\\d]+)*"
  );

  public record Token(String word, int offset) {}

  public static List<Token> tokens(String raw) {
    var out = new ArrayList<Token>();
    var matcher = TOKEN.matcher(raw);
    while (matcher.find()) {
      String word = matcher
        .group()
        .replace(",", "")
        .toLowerCase(Locale.ROOT)
        .replace('‑', '-')
        .replace('‐', '-');
      if (word.length() <= 180) out.add(new Token(word, matcher.start()));
    }
    return out;
  }

  public static String concept(List<String> words, int pos, int n) {
    return pos + n > words.size()
      ? null
      : concepts.get(String.join(" ", words.subList(pos, pos + n)));
  }

  // Longest match, bounded by five words. O(n) time and O(n) positions.
  public static Map<String, List<Integer>> index(String text) {
    var out = new HashMap<String, List<Integer>>();
    List<String> split = new ArrayList<>();
    for (var token : tokens(text)) {
      if (token.word.contains("-")) add(out, token.word, split.size());
      for (String s : token.word.split("-")) {
        add(out, s, split.size());
        split.add(s);
      }
    }
    for (int i = 0; i < split.size(); i++) for (int n = 5; n > 0; n--) {
      String c = concept(split, i, n);
      if (c != null) {
        add(out, c, i);
        i += n - 1;
        break;
      }
    }
    return out;
  }

  static void add(Map<String, List<Integer>> map, String key, int pos) {
    map.computeIfAbsent(key, k -> new ArrayList<>()).add(pos);
  }
}
