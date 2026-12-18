# Setup on Windows

## Run the packaged app

1. Install a Java 17 JDK. Set JAVA_HOME to the JDK directory. Start MariaDB using XAMPP's MySQL control or a standalone server. Verify the version with SELECT VERSION() in phpMyAdmin. Testing used standalone MariaDB 11.4.5. XAMPP releases vary.
2. In phpMyAdmin's SQL tab execute the statement in sql/create.sql. Use an empty finsight_db, or an existing FinSight database managed by these migrations. For an unrelated or untracked database create a separate schema. Never baseline unrelated tables. Grant a local account schema privileges including CREATE, ALTER, INDEX, REFERENCES, CREATE VIEW, SELECT, INSERT, UPDATE and DELETE (posting rebuilds only). Use a password-protected account.
3. Extract the ZIP into a writable folder. Open PowerShell there. The example below uses port 3306. Adjust it for your server.

```powershell
$env:DB_URL='jdbc:mariadb://127.0.0.1:3306/finsight_db'
.\Run-FinSight.ps1
```

If your execution policy disallows scripts, set the environment variables below in PowerShell and run the JAR directly.

```powershell
$env:DB_USER=Read-Host 'MariaDB user'
$env:DB_PASSWORD=[Net.NetworkCredential]::new('',(Read-Host 'MariaDB password' -AsSecureString)).Password
$env:ADMIN_BOOTSTRAP_PASSWORD=[Net.NetworkCredential]::new('',(Read-Host 'New admin password' -AsSecureString)).Password
& "$env:JAVA_HOME\bin\java.exe" -jar .\FinSight.jar
```

4. On first launch choose an admin password of at least 12 characters and at most 72 UTF-8 bytes. Spring hashes it with BCrypt after migrations. Later launches use the existing admin hash. Changing the environment value does not reset passwords.
5. Visit http://127.0.0.1:8080 and sign in as admin. Check http://127.0.0.1:8080/api/v1/health for UP. Create reader accounts in Administration. Stop with Ctrl+C. Keep the database and storage together when backing up. Use only one server per database.

## Environment

.env.example is documentation. PowerShell and Spring do not automatically load it. Set variables before running. Keep passwords outside Git.

| Variable | Meaning |
|---|---|
| DB_URL, DB_USER, DB_PASSWORD | MariaDB JDBC connection |
| ADMIN_BOOTSTRAP_PASSWORD | Initial admin password |
| STORAGE_ROOT | Absolute writable folder recommended. Defaults to storage under working directory |
| PORT | Local application port, default 8080 |
| MAX_MB, REQUEST_MB | PDF and multipart limits, defaults 100 and 105 |
| WORKERS | Default smaller of 4 or logical CPU count |
| NSE_ADAPTER_ENABLED | Reserved, adapter unavailable even if enabled |
| API_TARGET | Vite development proxy, default http://127.0.0.1:8080 |

## Rebuild from source

Install Maven 3.9 and Node.js 22.12+ with npm. Run .\Build.ps1 from the project directory. It installs locked frontend packages, runs tests, builds the UI, packages the backend and copies the new executable into the project root. Alternatively run npm ci, npm test and npm run build inside frontend, then mvn package in backend. Maven includes ../frontend/dist in the JAR. MariaDB integration tests require a separate test schema as described in TESTING.md.

For hot reload use mvn spring-boot:run in backend and npm run dev in frontend. Open the Vite URL, normally http://127.0.0.1:5173. Set STORAGE_ROOT explicitly to keep the same location across run modes.

## Troubleshooting

- Connection refused or access denied — check server, port, grants and credentials. Check for a separate MySQL service already using the port.
- Flyway validation error — check database identity and migration history. Preserve existing data and investigate before changing anything.
- Login fails — verify bootstrap settings and the existing user. Use the same host consistently for API and UI. A session expires on restart.
- No results — check job details, the current version, the review queue and filters. Local scans are manual or event-triggered.
- Missing file — restore the original bytes at the expected corpus location. Preserve the archive. Keep inbox, temp and corpus on the same filesystem for atomic moves.