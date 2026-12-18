-- Compare the optimizer without and with each index, without modifying schema.
EXPLAIN SELECT * FROM financial_metrics IGNORE INDEX (metric_period) WHERE company_id=1 AND metric_code='REVENUE' AND fiscal_year='FY2026-27' AND quarter='Q2';
EXPLAIN SELECT * FROM financial_metrics WHERE company_id=1 AND metric_code='REVENUE' AND fiscal_year='FY2026-27' AND quarter='Q2';

EXPLAIN SELECT * FROM filings IGNORE INDEX (latest) ORDER BY created_at DESC LIMIT 1;
EXPLAIN SELECT * FROM filings ORDER BY created_at DESC LIMIT 1;

EXPLAIN SELECT * FROM postings IGNORE INDEX (PRIMARY) WHERE term_id=1;
EXPLAIN SELECT * FROM postings WHERE term_id=1;

EXPLAIN SELECT * FROM jobs IGNORE INDEX (job_time) ORDER BY started_at DESC LIMIT 1;
EXPLAIN SELECT * FROM jobs ORDER BY started_at DESC LIMIT 1;

EXPLAIN SELECT * FROM search_history IGNORE INDEX (history_time) WHERE user_id=1 ORDER BY created_at DESC LIMIT 5;
EXPLAIN SELECT * FROM search_history WHERE user_id=1 ORDER BY created_at DESC LIMIT 5;
