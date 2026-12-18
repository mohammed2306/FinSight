# Test report

Windows 10.0.26300, Java 26.0.1 compiling with release 17, Maven 3.9.11, Spring Boot 3.5.7, standalone MariaDB 11.4.5 on a private loopback port, Node 24.14.1 and Chrome headless. Used a fresh finsight_test schema and separate storage. No real company filings or credentials are in the package.

| Executed check | Observed result |
|---|---|
| mvn package with DB_URL ending in /finsight_test | BUILD SUCCESS. 15 tests passed, zero skipped |
| DirectoryTest, four tests | Database health, ten seeded companies, unauthenticated rejection, non-admin rejection |
| EngineTest, five tests | Numeric and hyphen tokenization, synonym/Boolean/phrase/TF-IDF/trie, heap vs full sort, concurrency and benchmark |
| MetricsTest, three tests | Growth, margin, missing and zero denominators, units, Indian numbers, statement columns and financial query |
| PdfTest, three tests | Hash, corrupt/invalid PDF, wrong extension, password protection and per-page extraction with blank page |
| npm test and npm run build in frontend | Both filter tests passed and Vite built. Bundle-size advisory for the chart-enabled JavaScript chunk |
| tests/journey.cjs with the packaged JAR | Login, dashboard, browser upload, six extracted cells on page 2, phrase search, viewer fragment and HTTP 206. Comparison screen, structured query, QoQ and margin verified. Duplicate watcher/scan race, changed PDF, supersession, old version search, reindex, correction, assignment, two-company values, company CRUD and role checks passed |
| Restart check | Stopped the application, simulated an INDEXING version and RUNNING job in the disposable schema, restarted and found the revised document. This is a simulated state, not an uncontrolled mid-commit power loss |
| sql/reports.sql and sql/explain.sql | Ten report queries and five pairs of plans ran. See DATABASE_SCHEMA.md |

## Repeat the tests

1. Create an empty schema called finsight_test on localhost. Set DB_URL to jdbc:mariadb://127.0.0.1:3306/finsight_test, DB_USER and DB_PASSWORD to the dedicated test account, and ADMIN_BOOTSTRAP_PASSWORD to a new test password. Set STORAGE_ROOT to an unused absolute path outside the working library. Never point tests at the main library.
2. From frontend run npm ci, npm test and npm run build. From backend run mvn package. The Spring integration class skips unless DB_URL matches the loopback test schema and explicit port. The test expects the original ten company rows.
3. For the optional journey install Chrome. In the same test environment start the packaged application on port 18090. From a second terminal with the same test variables, enter tests and run npm install then npm test. Use fresh test storage and schema for each full journey. It writes TEST reports, changes an amount and creates test accounts. The Chrome runner uses the loopback URL and requires a local Chrome installation.
4. Stop and restart the same test application. From tests run node journey.cjs --restart. It authenticates again and checks that revised text is searchable. This command does not itself stage a crash.
5. For manual checks use DEMO_GUIDE.md. Try cancelling a multi-file job, retrying a failed item and removing a copy in disposable storage. These edge cases have not been exhaustively tested.

## Layout support

The extractor accepts explicit standalone or consolidated statement headings, an INR crore/lakh/million line, one repeated Quarter ended DD.MM.YYYY header per numeric column on the same line, and dictionary row labels. Sections may have their own basis, units and dates. EPS requires explicit rupee-per-share wording. Mixed headers, split rows, alternative reporting periods, multi-level tables and scans may need manual review. Unsupported rows can be skipped even if other rows succeed. Confirm every amount against its source.

| Documents | Result |
|---|---|
| Generated TEST financial results | Six cells from three rows and two quarter columns in the Chrome journey. Compared known values with fixture inputs |
| Nine seeded non-bank issuers | Unverified individually. No real source PDFs supplied |
| Seeded bank | Bank layout intentionally unsupported. Requires review |
| Scanned or encrypted documents | Review only, no OCR or password handling |

Run SELECT symbol, industry, CASE WHEN industry='Banking' THEN 'UNSUPPORTED' ELSE 'UNVERIFIED' END AS layout_status FROM companies ORDER BY symbol to list the starting coverage by company. The seed migration is the only source of company names.

No clean XAMPP installation, native JDK 17 run, permitted NSE retrieval, real-report accuracy study or 30–50 PDF rehearsal was performed. The benchmark is synthetic. The browser check verified the page URL and byte stream, not a pixel comparison of the native PDF renderer.