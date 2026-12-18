# HTTP API

Base /api/v1. JSON envelope fields are success, data, error and timestamp. PDF responses are binary. Use a cookie jar. GET /auth/csrf yields a token in data. Send it as X-CSRF-TOKEN with each write, including login. Fetch a new token after login. Use Content-Type application/json except for multipart uploads. The React client handles this in kit.jsx.

| Access | Methods and paths | Fields or behavior |
|---|---|---|
| Public | GET /health, /auth/csrf · POST /auth/login | username, password |
| Session | GET /auth/me · POST /auth/logout | username and role, or end session |
| Session | GET /companies, /companies/{id}, /companies/{id}/reports, /companies/{id}/metrics | Company and active values |
| Admin | POST /companies · PUT /companies/{id} · PATCH /companies/{id}/active | name, symbol, industry, aliases (comma separated). PATCH uses active boolean |
| Admin | POST /ingestion/scan, /ingestion/companies/{id}/scan | source INBOX or ALL. NSE unavailable |
| Admin | POST /ingestion/upload | Multipart file, company (numeric id), fy, quarter, type |
| Admin | GET /ingestion/sources, /ingestion/jobs, /ingestion/jobs/{id}, /ingestion/jobs/{id}/items | Latest 100 jobs and per-file progress |
| Admin | POST /ingestion/jobs/{id}/cancel, /ingestion/jobs/{id}/retry | Queue operations return job ID |
| Session | GET /reports | company (symbol), fy, quarter, type, status, page, size, sort=asc or desc |
| Session | GET /reports/{id}, /reports/{id}/versions, /reports/{id}/pages, /reports/{id}/pages/{n}, /reports/{id}/file | id always identifies a version. One-based page n. PDF supports Range |
| Admin | POST /reports/{id}/reindex · PATCH /reports/{id}/assign | Assignment uses company ID, fy, quarter and type for unassigned versions |
| Session | GET /search, /search/suggestions, /search/history | q, company (symbol), fy, quarter, type, includeOld, zero-based page, size up to 100. Suggestions use prefix |
| Session | GET /analytics/dashboard, /analytics/coverage, /analytics/metrics, /analytics/companies/{id}/trends | Trend uses metric and basis |
| Session | POST /analytics/compare | companies (ID array), metric, fy, quarter, basis |
| Admin | GET /admin/system-status, /admin/ingestion-logs, /admin/audit-log | Latest 200 log entries |
| Admin | GET and PUT /admin/settings | stability_seconds between 1 and 60 |
| Admin | GET and POST /admin/users | username, password and role USER or ADMIN |
| Admin | PATCH /admin/metrics/{id} | Empty object verifies. A value field creates a replacement with audit trail |

Example comparison body using two IDs from GET /companies

```json
{"companies":[1,2],"metric":"REVENUE","fy":"FY2026-27","quarter":"Q2","basis":"CONSOLIDATED"}
```

Types are QUARTERLY_RESULT, HALF_YEARLY, ANNUAL_REPORT or OTHER. Basis is CONSOLIDATED or STANDALONE. Quarter is Q1–Q4. Invalid queries return 400, missing login 401, denied role or stale token 403, missing records 404, relational conflicts 409 and upload validation 422. Async errors appear on the job. Duplicates count as skipped. Only report and search lists implement page-based navigation.
