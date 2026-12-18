# Search algorithms

Read Words.java, Engine.java, Library.java and FinancialQuery.java in that order. No external search engine runs here.

| Structure | Design and complexity |
|---|---|
| Token stream | Lowercase Unicode words, grouped digits, percentages and hyphens. ₹1,23,456.78 → 123456.78. Keep original text for quotes and evidence. Linear time and space for bounded terms. |
| Concept map | Longest match up to five tokens from concepts.txt. Original words and canonical @ keys coexist. O(n) bounded dictionary scan. |
| Hash map and sorted posting arrays | Expected constant dictionary lookup. Entries sort by document, version and page. Binary insertion O(log m) plus O(m) shift. Each position consumes space proportional to frequency. |
| Boolean AST | Recursive descent produces deferred evaluator nodes. Parentheses, unary NOT, implicit or explicit AND, then OR. O(q) parse time and space. Two pointers merge each pair in O(m+n) time and output space. NOT uses the page universe. |
| Phrase | Intersect word pages. For each first occurrence binary-search successive positions on the same page. With h starts, l words and maximum frequency f this takes O(h l log(f+1)) after intersections. |
| Ranking | Each matched distinct positive term contributes raw TF times max(0.01, ln(N/(DF+1))). Four pages and one matching page give ln(2) for TF=1. The floor prevents negative rewards for common terms. N and DF count pages, including superseded versions only on request. |
| Top K | Min-heap, evict smallest and sort survivors. O(H log K + K log K) time, O(K) heap for H hits. Pagination retains the first (page+1) × size hits. Scoring also uses binary lookup per query term. |
| Trie | Sorted child maps and depth-first completion, capped at eight active terms. O((prefix length + visited nodes) log alphabet) and space linear in unique prefix characters. |
| Reload | Per-version JDBC reads reconstruct posting arrays. CSV positions allow inspection. Reindex replaces the derived postings in one transaction and checks a sample term. |
| Snippets | Scan source tokens to locate a first matching position. Return up to 150 characters either side. React renders separate text nodes and mark, avoiding raw HTML. |

Stop words in stopwords.txt occupy real positions. Unquoted stop words act like the universe in an intersection. Quote them for literal searches. Omit them in OR branches because a universe branch matches all pages. Hyphenated compounds also index their parts. Stemming is disabled and no stemmer is included.

Examples include `"cash flow" AND operating`, `debt NOT short-term` and `(revenue OR income) AND "operating profit"`. Operators must be uppercase. For structured queries use the symbol or a configured alias with a metric, e.g. Show SYMBOL revenue in Q2 FY27. FY27 ends in March 2027. Explicit Boolean syntax routes to text search. Structured answers use active eligible metric rows. Growth requires both quarter and FY for calculated results.

## Reproducible benchmark

From backend run `mvn "-Dtest=EngineTest#syntheticBenchmark" test`. Synthetic TEST strings, one per page, one in five containing cash flow. Values below are measured microseconds on a Windows JDK 26 run, K=10. Query columns are medians of 31 runs. Build is a single sample including initialization. No real issuer PDFs were provided. This is a classroom benchmark with no warm-up or statistical performance claim.

| Pages | Build | cash | cash AND flow | cash OR assets | "cash flow" | contains cash |
|---:|---:|---:|---:|---:|---:|---:|
|100|14241|216|190|190|117|10|
|500|6177|55|122|336|82|32|
|1000|10725|63|84|312|140|47|

String.contains counts matches without ranking, normalization or snippets. On these tiny strings it was faster. The first build includes cold initialization. No latency estimate for 50 real reports can be inferred.
