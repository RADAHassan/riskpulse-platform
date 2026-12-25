<#
.SYNOPSIS
  Builds and tests the whole backend (all Maven modules) like the CI does.
.DESCRIPTION
  Some context tests of the services connect to PostgreSQL on localhost:5433 (the port of backend/docker-compose.yml),
  customer-service and transaction-service start their own database with Testcontainers. This script starts a
  throw-away PostgreSQL 17 with the databases of backend/docker/postgres/init, generates random secrets for the run,
  runs `mvnw verify` and removes the database container.
.EXAMPLE
  scripts/backend-test.ps1
  scripts/backend-test.ps1 -Modules risk-service,api-gateway
#>
[CmdletBinding()]
param([string[]]$Modules = @())

$ErrorActionPreference = 'Continue'   # docker/maven write progress to stderr; exit codes are checked explicitly
$root = Split-Path -Parent $PSScriptRoot
$backend = Join-Path $root 'backend'
$name = 'rp-backend-test-pg'
function New-Rand([int]$n) { -join ((48..57) + (65..90) + (97..122) | Get-Random -Count $n | ForEach-Object { [char]$_ }) }

docker info --format '{{.ServerVersion}}' *> $null
if ($LASTEXITCODE -ne 0) { throw 'Docker is not running (needed for PostgreSQL and Testcontainers).' }

$pw = New-Rand 24
docker rm -f $name *> $null
docker run -d --name $name -e POSTGRES_USER=fintech -e "POSTGRES_PASSWORD=$pw" -e POSTGRES_DB=postgres -p 5433:5432 `
    -v "$(Join-Path $backend 'docker/postgres/init'):/docker-entrypoint-initdb.d:ro" postgres:17 *> $null
if ($LASTEXITCODE -ne 0) { throw 'Could not start PostgreSQL (port 5433 already used?).' }
$ready = $false
for ($i = 0; $i -lt 60; $i++) {
    Start-Sleep -Seconds 2
    docker exec $name psql -U fintech -d audit_db -c 'select 1' *> $null   # last database of the init script
    if ($LASTEXITCODE -eq 0) { $ready = $true; break }
}
if (-not $ready) { docker rm -f $name *> $null; throw 'PostgreSQL did not become ready.' }

$env:DB_USER = 'fintech'
$env:DB_PASSWORD = $pw
$env:JWT_SECRET = New-Rand 62
$env:INTERNAL_SERVICE_TOKEN = New-Rand 40
$env:ADMIN_BOOTSTRAP_EMAIL = 'admin@test.local'
$env:ADMIN_BOOTSTRAP_PASSWORD = (New-Rand 14) + 'a1'

Push-Location $backend
try {
    $args = @('-B', '-ntp', '-fae', 'verify')
    if ($Modules.Count -gt 0) { $args = @('-pl', ($Modules -join ','), '-am') + $args }
    & .\mvnw.cmd @args
    $code = $LASTEXITCODE
} finally {
    Pop-Location
    docker rm -f $name *> $null
    'DB_PASSWORD', 'JWT_SECRET', 'INTERNAL_SERVICE_TOKEN', 'ADMIN_BOOTSTRAP_PASSWORD' | ForEach-Object { Remove-Item "env:$_" -ErrorAction SilentlyContinue }
}
exit $code
