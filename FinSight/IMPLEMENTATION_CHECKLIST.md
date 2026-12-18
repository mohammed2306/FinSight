# Delivery checklist

All eight phases are represented. An open item means the corresponding acceptance gate still requires evidence or implementation.

| Phase | Delivered files and purpose | Gate evidence |
|---|---|---|
| 1 Foundation | pom.xml, FinSight.java, Directory, V1, frontend | Both servers started, ten companies and health checked |
| 2 Database and storage | V2/V3, entities, repositories, Db, Storage, Pipeline | Flyway and JPA validated, duplicate and version journeys passed |
| 3 Processing | DocumentProcessor and Pdf | Two-page TEST extraction passed. Real report verification open |
| 4 DSA | Words, Engine, Library, FinancialQuery, EngineTest | Java tests, persistence, restoration, synthetic benchmark and browser results passed |
| 5 OS | Jobs, ContextDetector, IngestionSource | Watch event, competing scan, version change and simulated recovery tested. Full failure matrix open |
| 6 Metrics | Tables, Maths, Analysis and correction API | Synthetic evidence and comparison passed. Real layout audit open |
| 7 React | App, kit, Research, Companies, Intake and CSS | Main Chrome journey passed with TEST files |
| 8 Delivery | SQL, documentation, tests, scripts and executable | Packaged build tested locally. Clean XAMPP and real corpus checks open |

## Acceptance review

- [ ] 1. Clean machine XAMPP setup needs verification. Standalone MariaDB tested.
- [x] 2. Directory seed, add, edit and soft activation controls.
- [x] 3. Upload, inbox, SHA-256, deduplication and versioned files.
- [x] 4. Page extraction and low-text review on fixtures.
- [x] 5. Custom ranked, Boolean, phrase, heap and prefix search with tests.
- [x] 6. Search links to matching PDF page.
- [ ] 7. Queues, progress, cancellation, retry and recovery implemented. Full shutdown, cancellation, retry and overflow matrix not verified.
- [ ] 8. Source-linked extraction, corrections, comparison and trends on controlled layouts. Validate source accuracy on real reports.
- [x] 9. Dashboard uses API data.
- [x] 10. Session and role enforcement tested.
- [x] 11. ER diagram, measured EXPLAIN plans, report queries and labelled synthetic benchmark.
- [x] 12. Test results distinguish executed and unverified scenarios.
- [x] 13. Documentation set included.

Optional NSE automation unavailable. OCR and stemming are not included. Larger-corpus tests, arbitrary annual/half-year metric columns, per-issuer templates, complete endpoint pagination and uniform per-stage interfaces remain outside the verified implementation.