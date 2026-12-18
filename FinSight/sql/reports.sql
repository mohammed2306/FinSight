-- Read-only reporting examples. Use MariaDB 10.4+.
-- 1. Current revenue with traceability
SELECT c.name,m.fiscal_year,m.quarter,m.basis,m.value,m.unit,m.version_id,m.source_page
FROM current_metrics m JOIN companies c ON c.id=m.company_id
WHERE m.metric_code='REVENUE' ORDER BY c.name,m.fiscal_year,m.quarter;

-- 2. Quarterly coverage by active company
SELECT c.symbol,r.fiscal_year,COUNT(DISTINCT r.quarter) quarters_present
FROM companies c LEFT JOIN report_list r ON r.company_id=c.id AND r.is_active=1
WHERE c.active=1 GROUP BY c.symbol,r.fiscal_year;

-- 3. Review workload
SELECT status,COUNT(*) reports FROM document_versions GROUP BY status;

-- 4. Documents with revisions
SELECT document_id,COUNT(*) versions FROM document_versions GROUP BY document_id HAVING COUNT(*)>1;

-- 5. Last submission per company
SELECT symbol,created_at,file_name FROM
(SELECT symbol,created_at,file_name,ROW_NUMBER() OVER(PARTITION BY company_id ORDER BY created_at DESC,id DESC) seq FROM report_list) r WHERE seq=1;

-- 6. Terms present on more than one active page
SELECT term,df FROM terms WHERE df>1 ORDER BY df DESC LIMIT 20;

-- 7. Users who have not searched
SELECT username FROM users u WHERE NOT EXISTS(SELECT 1 FROM search_history s WHERE s.user_id=u.id);

-- 8. Stages with errors
SELECT j.type,l.stage,COUNT(*) errors FROM jobs j JOIN ingestion_logs l ON j.id=l.job_id
WHERE l.level='ERROR' GROUP BY j.type,l.stage;

-- 9. Extracted pages by company
SELECT r.symbol,COUNT(p.id) pages FROM report_list r JOIN document_pages p ON p.version_id=r.id
WHERE r.is_active=1 GROUP BY r.symbol;

-- 10. Latest unsuccessful searches
SELECT query_text,created_at FROM search_history WHERE result_count=0 ORDER BY created_at DESC LIMIT 10;
