ALTER TABLE companies ADD COLUMN IF NOT EXISTS bse_code VARCHAR(16) NULL;

UPDATE companies SET bse_code='500325' WHERE symbol='RELIANCE' AND bse_code IS NULL;
UPDATE companies SET bse_code='532540' WHERE symbol='TCS' AND bse_code IS NULL;
UPDATE companies SET bse_code='507685' WHERE symbol='WIPRO' AND bse_code IS NULL;
UPDATE companies SET bse_code='500087' WHERE symbol='CIPLA' AND bse_code IS NULL;
UPDATE companies SET bse_code='532454' WHERE symbol='BHARTIARTL' AND bse_code IS NULL;
UPDATE companies SET bse_code='543426' WHERE symbol='METROBRAND' AND bse_code IS NULL;
UPDATE companies SET bse_code='540975' WHERE symbol='ASTERDM' AND bse_code IS NULL;
UPDATE companies SET bse_code='532300' WHERE symbol='WOCKPHARMA' AND bse_code IS NULL;
UPDATE companies SET bse_code='500180' WHERE symbol='HDFCBANK' AND bse_code IS NULL;
UPDATE companies SET bse_code='500510' WHERE symbol='LT' AND bse_code IS NULL;

ALTER TABLE filings ADD COLUMN IF NOT EXISTS publication_date DATE NULL;
ALTER TABLE filings ADD COLUMN IF NOT EXISTS title VARCHAR(500) NULL;

ALTER TABLE document_versions ADD COLUMN IF NOT EXISTS summary TEXT NULL;
ALTER TABLE document_versions ADD COLUMN IF NOT EXISTS acquisition_method VARCHAR(32) NULL;

CREATE TABLE IF NOT EXISTS saved_searches (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  name VARCHAR(120) NOT NULL,
  query_text VARCHAR(512) NOT NULL,
  filters_json TEXT NULL,
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  FOREIGN KEY (user_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT IGNORE INTO metric_definitions(code, display_name, category, expected_unit_type) VALUES
('TOTAL_INCOME', 'Total income', 'Income', 'Money'),
('PROFIT_BEFORE_TAX', 'Profit before tax', 'Income', 'Money'),
('TOTAL_ASSETS', 'Total assets', 'Balance Sheet', 'Money'),
('TOTAL_LIABILITIES', 'Total liabilities', 'Balance Sheet', 'Money'),
('EQUITY', 'Total equity', 'Balance Sheet', 'Money'),
('OPERATING_CASH_FLOW', 'Operating cash flow', 'Cash Flow', 'Money'),
('INVESTING_CASH_FLOW', 'Investing cash flow', 'Cash Flow', 'Money'),
('FINANCING_CASH_FLOW', 'Financing cash flow', 'Cash Flow', 'Money');

CREATE OR REPLACE VIEW report_list AS
SELECT
  v.id,
  v.document_id,
  v.version_no,
  v.file_name,
  v.sha256,
  v.size_bytes,
  v.page_count,
  v.title,
  v.status,
  v.reason,
  v.summary,
  v.acquisition_method,
  v.is_active,
  v.file_missing,
  v.created_at,
  f.company_id,
  c.name,
  c.symbol,
  f.fiscal_year,
  f.quarter,
  f.report_type,
  f.source_name,
  f.source_url,
  f.publication_date
FROM document_versions v
JOIN documents d ON d.id = v.document_id
JOIN filings f ON f.id = d.filing_id
LEFT JOIN companies c ON c.id = f.company_id;
