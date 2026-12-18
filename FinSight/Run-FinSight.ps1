$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
if (!$env:DB_URL) { $env:DB_URL='jdbc:mariadb://127.0.0.1:3306/finsight_db' }
if (!$env:DB_USER) { $env:DB_USER=Read-Host 'MariaDB username' }
if (!$env:DB_PASSWORD) {
    $env:DB_PASSWORD=[System.Net.NetworkCredential]::new('',(Read-Host 'MariaDB password' -AsSecureString)).Password
}
if (!$env:ADMIN_BOOTSTRAP_PASSWORD) {
    $env:ADMIN_BOOTSTRAP_PASSWORD=[System.Net.NetworkCredential]::new('',(Read-Host 'Initial admin password (12+ characters, blank if already created)' -AsSecureString)).Password
}
if (!$env:STORAGE_ROOT) { $env:STORAGE_ROOT=Join-Path $PSScriptRoot 'storage' }
if (!$env:PORT) { $env:PORT='8080' }
$java=if($env:JAVA_HOME){Join-Path $env:JAVA_HOME 'bin\java.exe'}else{'java.exe'}
Write-Host "Open http://127.0.0.1:$env:PORT after Spring Boot starts. Press Ctrl+C to stop."
& $java -jar (Join-Path $PSScriptRoot 'FinSight.jar')
