$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
Push-Location frontend
try {
  npm.cmd ci
  if ($LASTEXITCODE) { throw 'npm ci failed' }
  npm.cmd test
  if ($LASTEXITCODE) { throw 'React utility tests failed' }
  npm.cmd run build
  if ($LASTEXITCODE) { throw 'Vite build failed' }
} finally { Pop-Location }
mvn.cmd -f backend/pom.xml package
if ($LASTEXITCODE) { throw 'Maven build failed' }
Copy-Item backend/target/finsight-0.1.0.jar FinSight.jar
