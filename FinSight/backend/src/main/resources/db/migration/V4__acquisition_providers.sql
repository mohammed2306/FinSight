ALTER TABLE companies ADD COLUMN IF NOT EXISTS ir_url VARCHAR(500) NULL;

CREATE TABLE IF NOT EXISTS acquisition_providers (
  code VARCHAR(32) PRIMARY KEY,
  display_name VARCHAR(100) NOT NULL,
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  configured BOOLEAN NOT NULL DEFAULT TRUE,
  available BOOLEAN NOT NULL DEFAULT FALSE,
  auth_status VARCHAR(40) NOT NULL DEFAULT 'UNKNOWN',
  last_checked_at DATETIME NULL,
  last_success_at DATETIME NULL,
  last_error VARCHAR(500) NULL,
  config_hint VARCHAR(500) NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT IGNORE INTO acquisition_providers(code, display_name, enabled, configured, available, auth_status, config_hint) VALUES
('NSE', 'NSE India', TRUE, TRUE, FALSE, 'OPEN', 'Public NSE corporate filings endpoint'),
('BSE', 'BSE India & Exchange Filings', TRUE, TRUE, FALSE, 'PUBLIC_FILINGS', 'Public BSE corporate filings and exchange archive attachments'),
('COMPANY_IR', 'Official Company IR', TRUE, TRUE, FALSE, 'PUBLIC', 'Configured per company via companies.ir_url'),
('LICENSED_API', 'Licensed Financial API', TRUE, FALSE, FALSE, 'MISSING_CREDENTIALS', 'Set LICENSED_API_URL and LICENSED_API_KEY environment variables'),
('INBOX', 'Local Inbox Watcher', TRUE, TRUE, TRUE, 'LOCAL', 'Place PDFs in STORAGE_ROOT/inbox'),
('UPLOAD', 'Manual Admin Upload', TRUE, TRUE, TRUE, 'AUTHENTICATED', 'Admin PDF upload in Acquisition Center');

CREATE TABLE IF NOT EXISTS job_company_results (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  job_id BIGINT NOT NULL,
  company_id BIGINT NOT NULL,
  symbol VARCHAR(32) NOT NULL,
  company_name VARCHAR(160) NOT NULL,
  discovered INT NOT NULL DEFAULT 0,
  downloaded INT NOT NULL DEFAULT 0,
  processed INT NOT NULL DEFAULT 0,
  duplicates INT NOT NULL DEFAULT 0,
  failed INT NOT NULL DEFAULT 0,
  status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
  error_message VARCHAR(500) NULL,
  updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  FOREIGN KEY (job_id) REFERENCES jobs(id),
  FOREIGN KEY (company_id) REFERENCES companies(id),
  UNIQUE KEY uq_job_company (job_id, company_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
