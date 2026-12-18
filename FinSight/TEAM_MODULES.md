# Suggested team ownership

| Owner | Responsibilities | Interface to teammates |
|---|---|---|
| DSA | Words, Engine, SearchEngine, Library and financial query interpretation | Receives PageText, returns sorted page hits and prefix suggestions |
| DBMS | Flyway, repositories, Db, SQL analysis, metric provenance and transactional version switch | Defines report_list, current_metrics, posting keys and audit rows |
| OS | Jobs, Pipeline, Storage, ContextDetector, PDFBox and WatchService | Returns durable job IDs, publishes immutable page inputs to the index |
| Web | Security, controllers, React UI, charting, session handling and Chrome tests | Presents source links and job states through the versioned API |

Joint review points are the ingestion commit, correction lineage, authorization and evidence links. Begin integration with tests/TEST-original.pdf on a separate database. Avoid changing applied migrations. Agree on new versioned migrations before extending the schema.
