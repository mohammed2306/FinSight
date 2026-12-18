UPDATE companies SET active = FALSE WHERE symbol IN ('TCS','CIPLA','METROBRAND','ASTERDM','WOCKPHARMA','HDFCBANK','LT');

INSERT INTO companies (name, symbol, exchange, industry, aliases, ir_url, bse_code, active) VALUES
('Reliance Industries', 'RELIANCE', 'NSE', 'Energy / Diversified', 'Reliance,RIL', 'https://www.ril.com/investors/financial-reporting', '500325', TRUE),
('Wipro', 'WIPRO', 'NSE', 'IT', 'Wipro', 'https://www.wipro.com/investors/', '507685', TRUE),
('Bharti Airtel', 'BHARTIARTL', 'NSE', 'Telecom', 'Airtel,Bharti Airtel', 'https://www.airtel.in/about-bharti/equity/results', '532454', TRUE),
('HCL Technologies', 'HCLTECH', 'NSE', 'IT', 'HCL,HCL Tech,HCLTech', 'https://www.hcltech.com/investors/results-reports', '532281', TRUE),
('Tech Mahindra', 'TECHM', 'NSE', 'IT', 'Tech Mahindra,TechM', 'https://www.techmahindra.com/investors/', '532755', TRUE),
('UltraTech Cement', 'ULTRACEMCO', 'NSE', 'Cement / Materials', 'UltraTech,UltraTech Cement', 'https://www.ultratechcement.com/investors/financials', '532538', TRUE),
('ICICI Bank', 'ICICIBANK', 'NSE', 'Banking', 'ICICI,ICICI Bank', 'https://www.icicibank.com/about-us/invest-relations', '532174', TRUE),
('Axis Bank', 'AXISBANK', 'NSE', 'Banking', 'Axis,Axis Bank', 'https://www.axisbank.com/shareholders-corner/financial-results-and-other-information/quarterly-results', '532215', TRUE),
('Kotak Mahindra Bank', 'KOTAKBANK', 'NSE', 'Banking', 'Kotak,Kotak Bank,Kotak Mahindra', 'https://www.kotak.com/en/investor-relations/financial-results.html', '500247', TRUE),
('Grasim Industries', 'GRASIM', 'NSE', 'Diversified / Materials', 'Grasim,Grasim Industries', 'https://www.grasim.com/investors/results-reports-and-presentations', '500300', TRUE)
ON DUPLICATE KEY UPDATE
  name = VALUES(name),
  industry = VALUES(industry),
  aliases = VALUES(aliases),
  ir_url = VALUES(ir_url),
  bse_code = VALUES(bse_code),
  active = TRUE,
  deleted_at = NULL;
