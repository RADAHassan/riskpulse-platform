<#
.SYNOPSIS
  End-to-end test through the API gateway, following the team API contract (/api/v1/**):
  auth -> client onboarding -> ownership (BOLA) -> transactions scored by the model -> human review -> audit -> ML -> metrics.
  PowerShell twin of scripts/e2e.sh (same steps, used locally on Windows).
.PARAMETER Gateway / Prometheus / Mlflow
  Base URLs (defaults: localhost stack from scripts/dev-up.ps1).
.NOTES
  Credentials: ADMIN_EMAIL / ADMIN_PASSWORD / ANALYST_EMAIL / ANALYST_PASSWORD environment variables, else infra/docker/.env.
#>
[CmdletBinding()]
param(
    [string]$Gateway = 'http://localhost:8080',
    [string]$Prometheus = 'http://localhost:9090',
    [string]$Mlflow = 'http://localhost:5000',
    [switch]$SkipPrometheus,
    [switch]$SkipMlflow
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$demoCsv = Join-Path $root 'ml/artifacts/demo_transactions.csv'
$envFile = Join-Path $root 'infra/docker/.env'
$cfg = @{}
if (Test-Path $envFile) { Get-Content $envFile | Where-Object { $_ -match '^[A-Z_]+=' } | ForEach-Object { $k, $v = $_ -split '=', 2; $cfg[$k] = $v } }
function Setting([string]$envName, [string]$fileKey, [string]$default = '') {
    $v = [Environment]::GetEnvironmentVariable($envName)
    if ($v) { return $v }
    if ($cfg[$fileKey]) { return $cfg[$fileKey] }
    return $default
}
$adminEmail = Setting 'ADMIN_EMAIL' 'ADMIN_BOOTSTRAP_EMAIL' 'admin@riskpulse.local'
$adminPassword = Setting 'ADMIN_PASSWORD' 'ADMIN_BOOTSTRAP_PASSWORD'
$analystEmail = Setting 'ANALYST_EMAIL' 'ANALYST_EMAIL' 'analyst@riskpulse.local'
$analystPassword = Setting 'ANALYST_PASSWORD' 'ANALYST_PASSWORD'
if (-not $adminPassword -or -not $analystPassword) { throw 'ADMIN_PASSWORD / ANALYST_PASSWORD are required (or infra/docker/.env).' }

$script:pass = 0; $script:fail = 0
function Check([string]$description, [bool]$condition) {
    if ($condition) { $script:pass++; Write-Host "  PASS $description" -ForegroundColor Green }
    else { $script:fail++; Write-Host "  FAIL $description" -ForegroundColor Red }
}

function Call([string]$Method, [string]$Path, [string]$Token = '', $Body = $null, [string]$IdempotencyKey = '') {
    $headers = @{}
    if ($Token) { $headers['Authorization'] = "Bearer $Token" }
    if ($IdempotencyKey) { $headers['Idempotency-Key'] = $IdempotencyKey }
    $params = @{ Uri = "$Gateway$Path"; Method = $Method; Headers = $headers; UseBasicParsing = $true; ContentType = 'application/json' }
    if ($null -ne $Body) { $params['Body'] = [Text.Encoding]::UTF8.GetBytes(($Body | ConvertTo-Json -Depth 6 -Compress)) }
    $respHeaders = @{}
    try {
        $resp = Invoke-WebRequest @params
        $status = [int]$resp.StatusCode; $text = $resp.Content; $respHeaders = $resp.Headers
    } catch {
        if ($_.Exception.Response) {
            $status = [int]$_.Exception.Response.StatusCode
            try { $reader = New-Object IO.StreamReader($_.Exception.Response.GetResponseStream()); $text = $reader.ReadToEnd() } catch { $text = '' }
        } else { $status = 0; $text = $_.Exception.Message }
    }
    if ($text -is [byte[]]) { $text = [Text.Encoding]::UTF8.GetString($text) }
    $json = $null
    if ($text) { try { $json = $text | ConvertFrom-Json } catch { $json = $null } }
    return [pscustomobject]@{ Status = $status; Body = $json; Raw = $text; Headers = $respHeaders }
}
function Login([string]$email, [string]$password) { (Call POST '/api/v1/auth/login' '' @{ email = $email; password = $password }) }
function NewKey { [guid]::NewGuid().ToString() }

# held-out ULB rows with a unique amount: ml-service replays their real components (feature bridge)
$demo = @{ fraud = @(); legit = @() }
$counts = @{}
$rows = Get-Content $demoCsv | Select-Object -Skip 1 | ForEach-Object { $c = $_ -split ','; [pscustomobject]@{ amount = [math]::Round([double]::Parse($c[0], [Globalization.CultureInfo]::InvariantCulture), 2); fraud = [int]$c[-1] } }
$rows | ForEach-Object { $counts[$_.amount] = 1 + [int]$counts[$_.amount] }
foreach ($r in $rows) { if ($counts[$r.amount] -eq 1 -and $r.amount -ge 1) { if ($r.fraud -eq 1) { $demo.fraud += $r.amount } else { $demo.legit += $r.amount } } }

Write-Host '== 1. platform is up'
Check 'gateway readiness is UP' ((Call GET '/actuator/health/readiness').Status -eq 200)
Check 'aggregated Swagger (auth-service API docs) is public' ((Call GET '/docs/auth/v3/api-docs').Status -eq 200)

Write-Host '== 2. authentication (A-01, A-02, A-05)'
$r = Login $adminEmail 'definitely-wrong-password-1'
Check 'wrong password -> 401 INVALID_CREDENTIALS' ($r.Status -eq 401 -and $r.Body.code -eq 'INVALID_CREDENTIALS')
$r = Login $adminEmail $adminPassword
Check 'admin login -> 200 with role ADMIN' ($r.Status -eq 200 -and $r.Body.user.role -eq 'ADMIN'); $admin = $r.Body.accessToken
# the ANALYST account is created by the admin (A-05); dev-up.ps1 does it, this keeps the test self-contained
$created = Call POST '/api/v1/auth/users' $admin @{ email = $analystEmail; role = 'ANALYST'; temporaryPassword = $analystPassword }
Check 'admin creates the analyst account (201, or 409 if it exists)' ($created.Status -in 201, 409)
$r = Login $analystEmail $analystPassword
Check 'analyst login -> 200 with role ANALYST' ($r.Status -eq 200 -and $r.Body.user.role -eq 'ANALYST'); $analyst = $r.Body.accessToken
Check 'login response never contains a password' (-not ($r.Raw -match 'password'))
# (PowerShell 5.1 does not always expose the body of a 401 on GET: the status is the contract here)
$anon = Call GET '/api/v1/transactions'
Check 'anonymous request -> 401 UNAUTHENTICATED' ($anon.Status -eq 401 -and ($null -eq $anon.Body -or $anon.Body.code -eq 'UNAUTHENTICATED'))
$r = Call GET '/internal/audit/events' $admin
# 403/404 on the gateway; on Kubernetes the ingress may serve the SPA (HTML): in every case no internal data
Check 'internal API is not exposed (no JSON data)' (($r.Status -in 401, 403, 404) -or ($r.Status -eq 200 -and $r.Raw -match '<html'))

Write-Host '== 3. client onboarding (A-01, C-01, C-07)'
$suffix = Get-Random -Maximum 999999
$pw = "E2e-$(Get-Random -Maximum 99999999)x1"
$clients = @()
foreach ($i in 1, 2) {
    $email = "e2e-$i-$suffix@client.test"
    $reg = Call POST '/api/v1/auth/register' '' @{ email = $email; password = $pw; role = 'ADMIN' }
    if ($i -eq 1) { Check 'register -> 201, role forced to CLIENT even if ADMIN is asked' ($reg.Status -eq 201 -and $reg.Body.role -eq 'CLIENT') }
    $tok = (Login $email $pw).Body.accessToken
    $p = Call POST '/api/v1/customers' $tok @{ firstName = 'E2E'; lastName = "Client$i"; phone = "+2126$(Get-Random -Minimum 10000000 -Maximum 99999999)"; birthDate = '1990-05-17'; address = "$i rue des Tests, Rabat" }
    $a = Call POST '/api/v1/customers/me/accounts' $tok @{ type = 'CHECKING'; currency = 'MAD' }
    $clients += [pscustomobject]@{ Email = $email; Token = $tok; ProfileStatus = $p.Status; Account = $a.Body }
}
Check 'customer profiles created (201)' (($clients | Where-Object ProfileStatus -eq 201).Count -eq 2)
Check 'checking accounts opened with a zero balance' (($clients | Where-Object { $_.Account.id -and [double]$_.Account.balance -eq 0 }).Count -eq 2)
$c1 = $clients[0]; $c2 = $clients[1]

Write-Host '== 4. ownership and roles (BOLA)'
Check 'client reads own account' ((Call GET "/api/v1/accounts/$($c1.Account.id)" $c1.Token).Status -eq 200)
Check 'client cannot read another client account (404)' ((Call GET "/api/v1/accounts/$($c1.Account.id)" $c2.Token).Status -eq 404)
Check 'client cannot list customers (403)' ((Call GET '/api/v1/customers' $c1.Token).Status -eq 403)
Check 'client cannot read the audit trail (403)' ((Call GET '/api/v1/audit/events' $c1.Token).Status -eq 403)
Check 'client cannot open the review queue (403)' ((Call GET '/api/v1/risk/reviews' $c1.Token).Status -eq 403)
Check 'client cannot read the model (403)' ((Call GET '/api/v1/ml/model/info' $c1.Token).Status -eq 403)
Check 'admin cannot create transactions (403)' ((Call POST '/api/v1/transactions/deposits' $admin @{ accountId = $c1.Account.id; amount = 10; currency = 'MAD'; method = 'CASH' } (NewKey)).Status -eq 403)

Write-Host '== 5. transactions scored by the model (T-01..T-05, I-03)'
$r = Call POST '/api/v1/transactions/deposits' $c1.Token @{ accountId = $c1.Account.id; amount = 5000.00; currency = 'MAD'; method = 'CASH'; description = 'e2e salary' }
Check 'deposit without Idempotency-Key -> 400 MISSING_IDEMPOTENCY_KEY' ($r.Status -eq 400 -and $r.Body.code -eq 'MISSING_IDEMPOTENCY_KEY')
$key = NewKey
$dep = Call POST '/api/v1/transactions/deposits' $c1.Token @{ accountId = $c1.Account.id; amount = 5000.00; currency = 'MAD'; method = 'CASH'; description = 'e2e salary' } $key
Check 'ordinary deposit accepted (201) and APPROVED' ($dep.Status -eq 201 -and $dep.Body.status -eq 'APPROVED')
Check 'client does not see the risk details' ($null -eq $dep.Body.risk)
$replay = Call POST '/api/v1/transactions/deposits' $c1.Token @{ accountId = $c1.Account.id; amount = 5000.00; currency = 'MAD'; method = 'CASH'; description = 'e2e salary' } $key
Check 'same Idempotency-Key and body -> original replayed (same id)' ($replay.Body.id -eq $dep.Body.id)
$reuse = Call POST '/api/v1/transactions/deposits' $c1.Token @{ accountId = $c1.Account.id; amount = 7000.00; currency = 'MAD'; method = 'CASH' } $key
Check 'same key, different body -> 409 IDEMPOTENCY_KEY_REUSED' ($reuse.Status -eq 409 -and $reuse.Body.code -eq 'IDEMPOTENCY_KEY_REUSED')
$bal = (Call GET "/api/v1/accounts/$($c1.Account.id)" $c1.Token).Body.balance
Check 'balance credited once (5000.00)' ([double]$bal -eq 5000)
Check 'withdrawal with a deposit method -> 400 INVALID_METHOD_FOR_TYPE' ((Call POST '/api/v1/transactions/withdrawals' $c1.Token @{ accountId = $c1.Account.id; amount = 10; currency = 'MAD'; method = 'CASH' } (NewKey)).Body.code -eq 'INVALID_METHOD_FOR_TYPE')
$tr = Call POST '/api/v1/transactions/transfers' $c1.Token @{ sourceAccountId = $c1.Account.id; destinationAccountNumber = $c2.Account.accountNumber; amount = 250.00; currency = 'MAD'; method = 'ONLINE'; description = 'e2e rent' } (NewKey)
Check 'transfer to another client accepted (201)' ($tr.Status -eq 201 -and $tr.Body.type -eq 'TRANSFER')
if ($tr.Body.status -eq 'APPROVED') { Check 'destination credited after approval' ([double](Call GET "/api/v1/accounts/$($c2.Account.id)" $c2.Token).Body.balance -eq 250) }
Check 'client 2 cannot read client 1 transaction (404)' ((Call GET "/api/v1/transactions/$($dep.Body.id)" $c2.Token).Status -eq 404)
Check 'client 1 lists own transactions' ((Call GET '/api/v1/transactions?size=50' $c1.Token).Body.totalElements -ge 2)

# real ULB rows: frauds and legit operations replayed through the model
$statuses = @()
foreach ($amount in ($demo.fraud | Select-Object -First 12)) {
    $statuses += (Call POST '/api/v1/transactions/deposits' $c1.Token @{ accountId = $c1.Account.id; amount = $amount; currency = 'MAD'; method = 'BANK_TRANSFER'; description = 'e2e ulb replay' } (NewKey)).Body.status
}
$flagged = ($statuses | Where-Object { $_ -ne 'APPROVED' }).Count
Check "fraud-like ULB rows are not all approved ($flagged/12 blocked or under review)" ($flagged -ge 1)
foreach ($amount in ($demo.legit | Select-Object -First 8)) {
    $statuses += (Call POST '/api/v1/transactions/deposits' $c2.Token @{ accountId = $c2.Account.id; amount = $amount; currency = 'MAD'; method = 'BANK_TRANSFER'; description = 'e2e ulb replay' } (NewKey)).Body.status
}
Check 'every transaction got a final status' (($statuses | Where-Object { $_ -in 'APPROVED', 'BLOCKED', 'UNDER_REVIEW' }).Count -eq $statuses.Count)

Write-Host '== 6. human review (R-01..R-03, I-04)'
$all = Call GET '/api/v1/transactions?size=100' $analyst
$scored = @($all.Body.content | Where-Object { $_.risk })
Check 'analyst sees every transaction with the model decision' ($all.Status -eq 200 -and $scored.Count -ge 1)
Check 'risk details carry probability, uncertainty and model version' (($scored | Where-Object { $_.risk.modelVersion -and $null -ne $_.risk.uncertainty }).Count -ge 1)
$queue = Call GET '/api/v1/risk/reviews?status=PENDING&size=100' $analyst
Check 'review queue reachable by the analyst' ($queue.Status -eq 200)
$case = $queue.Body.content | Where-Object { $_.transactionId -in ($scored.id) } | Select-Object -First 1
if (-not $case) { $case = $queue.Body.content | Select-Object -First 1 }
Check 'review queue is not empty' ($null -ne $case)
if ($case) {
    Check 'review exposes reason, probability, uncertainty, model version' ($case.assessment.reason -and $case.assessment.modelVersion)
    Check 'admin cannot give a verdict (403)' ((Call POST "/api/v1/risk/reviews/$($case.id)/verdict" $admin @{ verdict = 'APPROVE'; comment = 'not allowed' }).Status -eq 403)
    Check 'comment shorter than 5 characters -> 400' ((Call POST "/api/v1/risk/reviews/$($case.id)/verdict" $analyst @{ verdict = 'APPROVE'; comment = 'ok' }).Status -eq 400)
    $v = Call POST "/api/v1/risk/reviews/$($case.id)/verdict" $analyst @{ verdict = 'BLOCK'; comment = 'e2e: pattern matches a known fraud burst' }
    Check 'analyst blocks the transaction (200, DONE)' ($v.Status -eq 200 -and $v.Body.status -eq 'DONE' -and $v.Body.verdict -eq 'BLOCK')
    Check 'second verdict -> 409 REVIEW_ALREADY_DONE' ((Call POST "/api/v1/risk/reviews/$($case.id)/verdict" $analyst @{ verdict = 'APPROVE'; comment = 'changed my mind' }).Body.code -eq 'REVIEW_ALREADY_DONE')
    $final = $null
    foreach ($i in 1..10) { $final = (Call GET "/api/v1/transactions/$($case.transactionId)" $analyst).Body.status; if ($final -eq 'BLOCKED') { break }; Start-Sleep -Milliseconds 500 }
    Check 'transaction reflects the human verdict (BLOCKED)' ($final -eq 'BLOCKED')
}

Write-Host '== 7. audit trail (AU-01, I-06)'
$ev = $null
foreach ($i in 1..10) { $ev = Call GET '/api/v1/audit/events?eventType=RISK_DECISION&size=50' $admin; if ($ev.Body.totalElements -ge 1) { break }; Start-Sleep -Milliseconds 500 }
Check 'RISK_DECISION events recorded with the model version' ($ev.Body.totalElements -ge 1 -and ($ev.Body.content | Where-Object { $_.payload.modelVersion }).Count -ge 1)
if ($case) {
    $vv = $null
    foreach ($i in 1..10) { $vv = Call GET "/api/v1/audit/events?eventType=REVIEW_VERDICT&entityId=$($case.transactionId)" $admin; if ($vv.Body.totalElements -ge 1) { break }; Start-Sleep -Milliseconds 500 }
    Check 'the analyst verdict is audited (REVIEW_VERDICT, actor ANALYST)' ($vv.Body.totalElements -ge 1 -and $vv.Body.content[0].actorRole -eq 'ANALYST')
}
Check 'analyst cannot read the audit trail (403)' ((Call GET '/api/v1/audit/events' $analyst).Status -eq 403)

Write-Host '== 8. model through the gateway (read only)'
$mi = Call GET '/api/v1/ml/model/info' $analyst
Check 'model info reachable by staff' ($mi.Status -eq 200 -and $mi.Body.model_version)
if ($mi.Body) { Write-Host "     model: $($mi.Body.model_version) registry v$($mi.Body.registry_version) via $($mi.Body.model_source)" }
Check 'projections endpoint (PCA / t-SNE / UMAP)' ((Call GET '/api/v1/ml/projections' $analyst).Status -eq 200)
Check '/predict is not exposed through the gateway (403)' ((Call POST '/api/v1/ml/predict' $analyst @{ amount = 1 }).Status -eq 403)

if (-not $SkipMlflow) {
    Write-Host '== 9. MLflow registry'
    try { $code = (Invoke-WebRequest -UseBasicParsing "$Mlflow/api/2.0/mlflow/registered-models/alias?name=riskpulse-fraud&alias=champion").StatusCode } catch { $code = 0 }
    Check 'model riskpulse-fraud has a champion alias' ($code -eq 200)
}

if (-not $SkipPrometheus) {
    Write-Host '== 10. Prometheus metrics'
    function Query([string]$expr) {
        try { $v = (Invoke-RestMethod -Uri "$Prometheus/api/v1/query?query=$([uri]::EscapeDataString($expr))").data.result } catch { return 0 }
        if ($v.Count -eq 0) { return 0 } else { return [double]$v[0].value[1] }
    }
    foreach ($i in 1..12) { if ((Query 'sum(fintech_transactions_created_total)') -gt 0 -and (Query 'sum(riskpulse_ml_predictions_total)') -gt 0) { break }; Start-Sleep -Seconds 5 }
    Check 'fintech_transactions_created_total > 0' ((Query 'sum(fintech_transactions_created_total)') -gt 0)
    Check 'fintech_risk_decisions_total > 0' ((Query 'sum(fintech_risk_decisions_total)') -gt 0)
    Check 'riskpulse_ml_predictions_total > 0' ((Query 'sum(riskpulse_ml_predictions_total)') -gt 0)
    Check 'fintech_risk_reviews_pending is exported' ((Invoke-RestMethod -Uri "$Prometheus/api/v1/query?query=fintech_risk_reviews_pending").data.result.Count -ge 1)
    Check 'all scrape targets are up' ((Query 'count(up{job=~"riskpulse-.*"} == 0) or vector(0)') -eq 0)
}

Write-Host ''
Write-Host "e2e: $script:pass passed, $script:fail failed"
if ($script:fail -gt 0) { exit 1 }
