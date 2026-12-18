# Database design

Use sql/create.sql only for initial schema creation. Flyway V1 seeds the company directory, V2 creates the library and operational schema, V3 seeds aliases. Spring creates the first administrator after migration using an environment password and BCrypt. Hibernate validates mapped entities. The schema SQL under backend/src/main/resources/db/migration is authoritative.

```mermaid
erDiagram
  companies ||--o{ filings : submits
  filings ||--o| documents : identifies
  documents ||--o{ document_versions : retains
  document_versions ||--o{ document_pages : contains
  document_pages ||--o{ postings : has
  terms ||--o{ postings : appears
  document_pages ||--o{ financial_metrics : evidences
  metric_definitions ||--o{ financial_metrics : defines
  companies ||--o{ financial_metrics : owns
  financial_metrics o|--o| financial_metrics : corrects
  users ||--o{ search_history : queries
  users o|--o{ jobs : requests
  jobs ||--o{ job_items : tracks
  job_items o|--o{ ingestion_logs : records
  document_versions o|--o{ job_items : produces
  users ||--o{ audit_log : changes
  system_settings {
    string setting_key PK
    string setting_value
  }
```

## Keys and dependencies

A company has one unique symbol. A filing represents a company, FY, quarter and report type. A null company temporarily holds unassigned evidence. The document is the stable identity. A version is unique by document and revision number and separately by document and hash. A page number is unique within its version. Postings use a term/version/page key and join to the corresponding page. Splitting tables removes repeated company and metric descriptions and separates many-to-many term occurrences.

The design is 3NF-oriented with deliberate exceptions. TF, DF, page counts, job counters and the active pointer are derived caches. Positions and aliases are compact delimited lists. Financial metrics repeat company and document identifiers for reporting. Their dates may differ from the filing date because statements contain comparative columns. Updates affecting active versions, pages and postings use one transaction. Existing metric evidence stays intact when corrected. current_metrics selects active nonmissing versions and excludes replaced rows. report_list omits storage paths.

## Five EXPLAIN comparisons

Executed sql/explain.sql on MariaDB 11.4.5 after the TEST journey. The first statement in each pair uses IGNORE INDEX to reproduce the plan without that access path. The second lets the optimizer choose. No production index is dropped. These are estimated rows, not elapsed times.

| Query | Without target index | With index | Interpretation |
|---|---|---|---|
| Metric by period | ref on metric_code, 7 | ref on metric_period, 1 | Composite key narrows company, code and period |
| Latest filing | ALL, 3, filesort | index latest, 1 | Reverse timestamp order can satisfy LIMIT |
| Term postings | ALL, 99 | ref PRIMARY, 3 | First component of composite PK restricts postings |
| Recent job | ALL, 14, filesort | index job_time, 1 | Ordered index avoids sorting |
| User history | ALL, 13, filesort | range history_time, 13 | Ordering improves even when user selectivity is low |

The sample is small and the plans may change with real data. sql/reports.sql contains ten read-only exercises including a window function, joins, grouping, HAVING and NOT EXISTS. Execute them in phpMyAdmin with the desired database selected.
