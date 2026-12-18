CREATE TABLE companies (
 id BIGINT PRIMARY KEY AUTO_INCREMENT,
 name VARCHAR(160) NOT NULL,
 symbol VARCHAR(32) NOT NULL UNIQUE,
 exchange VARCHAR(16) NOT NULL DEFAULT 'NSE',
 industry VARCHAR(100) NOT NULL,
 active BOOLEAN NOT NULL DEFAULT TRUE,
 deleted_at DATETIME NULL,
 created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT INTO companies(name,symbol,industry) VALUES
('Reliance Industries','RELIANCE','Energy / Diversified'),
('Tata Consultancy Services','TCS','IT'),
('Wipro','WIPRO','IT'),
('Cipla','CIPLA','Pharmaceuticals'),
('Bharti Airtel','BHARTIARTL','Telecom'),
('Metro Brands','METROBRAND','Retail'),
('Aster DM Quality Care','ASTERDM','Healthcare'),
('Wockhardt','WOCKPHARMA','Pharmaceuticals'),
('HDFC Bank','HDFCBANK','Banking'),
('Larsen & Toubro','LT','Engineering / Infrastructure');
