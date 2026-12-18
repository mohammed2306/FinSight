package com.finsight.dsa;

import static com.finsight.dsa.Words.*;

import java.util.*;
import java.util.concurrent.locks.*;
import java.util.regex.*;
import org.springframework.stereotype.Component;

@Component
public class Engine implements SearchEngine {

  private final Map<String, ArrayList<PostingEntry>> index = new HashMap<>();
  private final TreeMap<Page, String> pages = new TreeMap<>();
  private final Map<String, Integer> dfs = new HashMap<>();
  private int active;
  private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock(true);
  private final Trie root = new Trie();

  // Prefix traversal O(prefix + nodes visited), O(total characters) storage.
  static class Trie {

    TreeMap<Character, Trie> children = new TreeMap<>();
    String end;

    void add(String word) {
      Trie t = this;
      for (char c : word.toCharArray())
        t = t.children.computeIfAbsent(c, k -> new Trie());
      t.end = word;
    }

    void visit(List<String> out, Map<String, Integer> df) {
      if (out.size() >= 8) return;
      if (end != null && df.getOrDefault(end, 0) > 0) out.add(end);
      for (var t : children.values()) {
        if (out.size() >= 8) break;
        t.visit(out, df);
      }
    }
  }

  public List<String> suggest(String prefix) {
    lock.readLock().lock();
    try {
      var out = new ArrayList<String>();
      Trie node = root;
      for (char c : prefix.toLowerCase(Locale.ROOT).toCharArray()) {
        node = node.children.get(c);
        if (node == null) return out;
      }
      node.visit(out, dfs);
      return out;
    } finally {
      lock.readLock().unlock();
    }
  }

  public Map<String, Integer> stats() {
    lock.readLock().lock();
    try {
      return Map.of("terms", index.size(), "pages", active);
    } finally {
      lock.readLock().unlock();
    }
  }

  public void write(Runnable change) {
    lock.writeLock().lock();
    try {
      change.run();
    } finally {
      lock.writeLock().unlock();
    }
  }

  static final Comparator<PostingEntry> order = Comparator.comparing(
    PostingEntry::page
  );

  // Sorted array insertion O(log m) lookup, O(m) worst case shift per term.
  public void indexDocument(
    Page p,
    String text,
    Map<String, List<Integer>> positions
  ) {
    write(() -> {
      if (pages.putIfAbsent(p, text) != null) throw new IllegalStateException(
        "Page already indexed"
      );
      if (p.active()) active++;
      positions.forEach((w, pos) -> {
        var list = index.computeIfAbsent(w, s -> {
          if (!s.startsWith("@") && !STOP.contains(s)) root.add(s);
          return new ArrayList<>();
        });
        var e = new PostingEntry(
          p,
          pos.stream().mapToInt(Integer::intValue).toArray()
        );
        list.add(-Collections.binarySearch(list, e, order) - 1, e);
        if (p.active()) dfs.merge(w, 1, Integer::sum);
      });
    });
  }

  // O(total postings) time, in-place removal.
  public void removeDocument(long version) {
    write(() -> {
      pages.keySet().removeIf(p -> {
        if (p.version() != version) return false;
        if (p.active()) active--;
        return true;
      });
      index.forEach((w, list) ->
        list.removeIf(e -> {
          if (e.page().version() != version) return false;
          if (e.page().active()) dfs.merge(w, -1, Integer::sum);
          return true;
        })
      );
      index.values().removeIf(List::isEmpty);
    });
  }

  // Two sorted inputs. O(m+n) time and output space.
  static List<Page> merge(List<Page> a, List<Page> b, String op) {
    List<Page> out = new ArrayList<>();
    int i = 0,
      j = 0;
    while (i < a.size() || j < b.size()) {
      int c =
        i == a.size() ? 1 : j == b.size() ? -1 : a.get(i).compareTo(b.get(j));
      if (c == 0) {
        if (!op.equals("NOT")) out.add(a.get(i));
        i++;
        j++;
      } else if (c < 0) {
        if (!op.equals("AND")) out.add(a.get(i));
        i++;
      } else {
        if (op.equals("OR")) out.add(b.get(j));
        j++;
      }
    }
    return out;
  }

  List<Page> matches(String w) {
    var list = index.get(w);
    return list == null
      ? List.of()
      : list.stream().map(PostingEntry::page).toList();
  }

  PostingEntry posting(String word, Page p) {
    var list = index.get(word);
    if (list == null) return null;
    int at = Collections.binarySearch(list, new PostingEntry(p, null), order);
    return at < 0 ? null : list.get(at);
  }

  interface Node {
    List<Page> eval(Set<String> scoring);
  }

  Node combine(Node a, String op, Node b) {
    return s -> merge(a.eval(s), b.eval(s), op);
  }

  // Parser O(q) space and time with fixed phrase dictionary bound. Closures are AST nodes.
  class Parser {

    List<String> items = new ArrayList<>();
    int i;

    Parser(String query) {
      if (
        query == null || query.length() > 500
      ) throw new IllegalArgumentException("Enter up to 500 characters");
      var m = Pattern.compile("\"[^\"]*\"|[()]|[^\\s()\"]+|\"").matcher(query);
      while (m.find()) {
        String t = m.group();
        if (t.equals("\"")) throw new IllegalArgumentException(
          "Unclosed quote"
        );
        if (
          t.startsWith("\"") ||
          List.of("(", ")", "AND", "OR", "NOT").contains(t)
        ) items.add(t);
        else for (var token : tokens(t)) items.add(token.word());
      }
    }

    boolean take(String token) {
      if (i < items.size() && items.get(i).equals(token)) {
        i++;
        return true;
      }
      return false;
    }

    Node parse() {
      Node n = expr();
      if (i != items.size()) throw new IllegalArgumentException("Unexpected )");
      return n;
    }

    Node expr() {
      Node n = and();
      while (take("OR")) n = combine(n, "OR", and());
      return n;
    }

    Node and() {
      Node n = factor();
      while (i < items.size() && !Set.of("OR", ")").contains(items.get(i))) {
        take("AND");
        n = combine(n, "AND", factor());
      }
      return n;
    }

    Node factor() {
      if (take("NOT")) {
        Node n = factor();
        return s ->
          merge(
            new ArrayList<>(pages.keySet()),
            n.eval(new HashSet<>()),
            "NOT"
          );
      }
      if (take("(")) {
        Node n = expr();
        if (!take(")")) throw new IllegalArgumentException("Missing )");
        return n;
      }
      if (
        i >= items.size() || Set.of("AND", "OR", ")").contains(items.get(i))
      ) throw new IllegalArgumentException("Expected a search term");
      String word = items.get(i);
      if (word.startsWith("\"")) {
        i++;
        var words = tokens(word.replace('-', ' '))
          .stream()
          .map(Token::word)
          .toList();
        if (words.isEmpty()) throw new IllegalArgumentException("Empty phrase");
        return s -> {
          s.addAll(words);
          List<Page> common = matches(words.get(0));
          for (int j = 1; j < words.size(); j++) common = merge(
            common,
            matches(words.get(j)),
            "AND"
          );
          return common
            .stream()
            .filter(p -> phrase(words, p))
            .toList();
        };
      }
      for (int n = 5; n > 0; n--) {
        String key = concept(items, i, n);
        if (key != null) {
          i += n;
          return s -> {
            s.add(key);
            return matches(key);
          };
        }
      }
      i++;
      if (STOP.contains(word)) return s -> new ArrayList<>(pages.keySet());
      return s -> {
        s.add(word);
        return matches(word);
      };
    }
  }

  // Binary positional lookups per first-word occurrence, no cross-page adjacency.
  boolean phrase(List<String> words, Page p) {
    outer: for (int pos : posting(words.get(0), p).positions()) {
      for (int j = 1; j < words.size(); j++) if (
        Arrays.binarySearch(posting(words.get(j), p).positions(), pos + j) < 0
      ) continue outer;
      return true;
    }
    return false;
  }

  record Ranked(Page page, double score, int position) {}

  static final Comparator<Ranked> rank = Comparator.comparingDouble(
    Ranked::score
  ).thenComparing(Ranked::page, Comparator.reverseOrder());

  public static boolean ok(String filter, String value) {
    return filter == null || filter.isBlank() || filter.equalsIgnoreCase(value);
  }

  public SearchResult search(Query q, int k) {
    lock.readLock().lock();
    try {
      Set<String> scoring = new LinkedHashSet<>();
      var candidates = new Parser(q.q()).parse().eval(scoring);
      if (
        scoring.isEmpty() && !q.q().contains("NOT")
      ) throw new IllegalArgumentException(
        "Use a searchable term or quoted phrase"
      );
      var heap = new PriorityQueue<Ranked>(rank);
      int count = 0;
      // Bounded top K O(hits log K) heap time, O(K) space.
      for (var p : candidates) {
        if (
          (!q.includeOld() && !p.active()) ||
          !ok(q.company(), p.symbol()) ||
          !ok(q.fy(), p.fy()) ||
          !ok(q.quarter(), p.quarter()) ||
          !ok(q.type(), p.type())
        ) continue;
        count++;
        double score = 0;
        int start = Integer.MAX_VALUE;
        for (String w : scoring) {
          var e = posting(w, p);
          if (e == null) continue;
          int df = q.includeOld()
            ? index.get(w).size()
            : dfs.getOrDefault(w, 0);
          int total = q.includeOld() ? pages.size() : active;
          score += e.tf() * Math.max(.01, Math.log((double) total / (df + 1)));
          start = Math.min(start, e.positions()[0]);
        }
        heap.offer(new Ranked(p, score, start));
        if (heap.size() > k) heap.poll();
      }
      return new SearchResult(
        count,
        heap.stream().sorted(rank.reversed()).map(this::snippet).toList()
      );
    } finally {
      lock.readLock().unlock();
    }
  }

  Hit snippet(Ranked r) {
    String text = pages.get(r.page());
    int start = 0,
      end = 0,
      pos = 0;
    for (var token : tokens(text)) {
      pos += token.word().split("-").length;
      if (pos > r.position()) {
        start = token.offset();
        end = start;
        while (
            end < text.length() &&
            !Character.isWhitespace(text.charAt(end)) &&
            end - start < 180
          )
          end++;
        break;
      }
    }
    return new Hit(
      r.page(),
      r.score(),
      text.substring(Math.max(0, start - 150), start),
      text.substring(start, end),
      text.substring(end, Math.min(text.length(), end + 150))
    );
  }
}
