# FinSight
Local financial report search engine · Java 17 · Spring Boot 3 · MariaDB · React 18

The executable **FinSight.jar** includes the compiled React interface. On Windows, create the database with sql/create.sql, set JAVA_HOME and run Run-FinSight.ps1. See [SETUP.md](SETUP.md) before first use. Log in as admin using the password you choose. No database, account credentials or company statements are bundled.

Start with the [ten-minute demo](DEMO_GUIDE.md) in an isolated test schema. For actual filings, upload a permitted PDF with its metadata or use the inbox. Financial values are rule-based candidates with page links and require checking against the original document. Do not rely on the extraction for investment decisions.

## Project map

- backend/src/main/java/com/finsight — API, access control, storage, PDF processing, DSA, concurrency and analytics
- backend/src/main/resources — configuration, synonyms, stop words and Flyway SQL
- frontend/src — dashboard, search, library, companies, viewer, comparison, ingestion and administration
- tests — optional Chrome journey and isolated synthetic TEST PDFs
- sql — database creation, EXPLAIN and reporting exercises

## Read next

[Implementation status](IMPLEMENTATION_CHECKLIST.md) · [Test evidence](TESTING.md) · [Architecture](ARCHITECTURE.md) · [Search algorithms](DSA_DOCUMENTATION.md) · [Database](DATABASE_SCHEMA.md) · [API](API_DOCUMENTATION.md) · [Team modules](TEAM_MODULES.md) · [Viva](VIVA_NOTES.md)

The optional NSE adapter is unavailable. OCR is out of scope. Real issuer layouts remain unverified. Use this as an academic, single-machine application with trusted local documents.