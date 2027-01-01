<#
.SYNOPSIS
  Runs a load / high-availability experiment on the kind cluster and records the measurements.
.DESCRIPTION
  Scenario 'load'   : k6 Normal -> High -> Overload -> Recovery through the ingress; the HPA scales the services.
  Scenario 'kill'   : steady load + a random application pod killed every few seconds.
  Scenario 'scale0' : steady load + a service scaled to 0 for 30 s, then restored.
  Scenario 'drain'  : steady load + one worker node drained, then uncordoned.
  Every 5 s the cluster is sampled (replicas, pod CPU/RAM, HPA). Results (CSV) go to infra/load-tests/results/<scenario>/.
  The gateway rate limits are raised for the duration of the experiment ("load-test mode") and restored afterwards.
#>
[CmdletBinding()]
param(
    [ValidateSet('load', 'kill', 'scale0', 'drain')][string]$Scenario = 'load',
    [string]$Target = 'risk-service',
    [string]$Namespace = 'riskpulse',
    [string]$Base = 'http://localhost:8088',
    [string]$HostHeader = 'riskpulse.localtest.me',
    [int]$Steady = 150
)

$ErrorActionPreference = 'Continue'
$root = Split-Path -Parent $PSScriptRoot
$out = Join-Path $root "infra/load-tests/results/$Scenario"
New-Item -ItemType Directory -Force $out | Out-Null
$deployments = 'api-gateway', 'auth-service', 'customer-service', 'transaction-service', 'risk-service', 'notification-service', 'audit-service', 'ml-serving', 'frontend'
function Step($t) { Write-Host "==> $t" -ForegroundColor Cyan }

Step 'Load-test mode: raising the gateway rate limits (restored at the end)'
$oldLogin = kubectl -n $Namespace get cm riskpulse-config -o jsonpath='{.data.RATE_LIMIT_LOGIN_PER_MINUTE}'
$oldDefault = kubectl -n $Namespace get cm riskpulse-config -o jsonpath='{.data.RATE_LIMIT_DEFAULT_PER_MINUTE}'
$patch = Join-Path $env:TEMP 'rp-ratelimit.json'
Set-Content -Path $patch -Encoding ascii -Value '{"data":{"RATE_LIMIT_LOGIN_PER_MINUTE":"1000000","RATE_LIMIT_DEFAULT_PER_MINUTE":"1000000"}}'
kubectl -n $Namespace patch cm riskpulse-config --type merge --patch-file $patch | Out-Null
kubectl -n $Namespace rollout restart deploy/api-gateway | Out-Null
kubectl -n $Namespace rollout status deploy/api-gateway --timeout=300s | Out-Null

$samples = Join-Path $out 'samples.csv'
$header = 'epoch,iso,cpu_m,mem_mi,' + (($deployments | ForEach-Object { "replicas_$_" }) -join ',')
Set-Content -Path $samples -Value $header -Encoding ascii

# background sampler (every 5 s)
$sampler = Start-Job -ArgumentList $samples, $Namespace, ($deployments -join ',') {
    param($file, $ns, $deps)
    $env:Path = [Environment]::GetEnvironmentVariable('Path', 'Machine') + ';' + [Environment]::GetEnvironmentVariable('Path', 'User')
    $names = $deps -split ','
    while ($true) {
        $epoch = [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
        $top = kubectl -n $ns top pods --no-headers 2>$null
        $cpu = 0; $mem = 0
        foreach ($l in $top) { $p = $l -split '\s+'; if ($p.Count -ge 3) { $cpu += [int]($p[1] -replace 'm', ''); $mem += [int]($p[2] -replace 'Mi', '') } }
        $json = kubectl -n $ns get deploy -o json 2>$null | ConvertFrom-Json
        $rep = @{}; foreach ($d in $json.items) { $rep[$d.metadata.name] = [int]$d.status.readyReplicas }
        $vals = ($names | ForEach-Object { if ($rep.ContainsKey($_)) { $rep[$_] } else { 0 } }) -join ','
        Add-Content -Path $file -Value "$epoch,$([DateTime]::UtcNow.ToString('o')),$cpu,$mem,$vals" -Encoding ascii
        Start-Sleep -Seconds 5
    }
}

$k6csv = Join-Path $out 'k6.csv'
$k6env = @('-e', "BASE_URL=$Base", '-e', "HOST_HEADER=$HostHeader")
$events = Join-Path $out 'events.log'
Remove-Item $events -ErrorAction SilentlyContinue
try {
    if ($Scenario -eq 'load') {
        Step 'k6: Normal -> High -> Overload -> Recovery'
        k6 run @k6env --out "csv=$k6csv" --summary-export (Join-Path $out 'k6-summary.json') (Join-Path $root 'infra/load-tests/k6/load.js')
    } else {
        Step "k6 steady load (${Steady}s) + chaos '$Scenario'"
        $chaos = Join-Path $root 'infra/load-tests/chaos/chaos.ps1'
        $job = Start-Job -ArgumentList $chaos, $Scenario, $Target, $events {
            param($script, $scenario, $target, $log)
            Start-Sleep -Seconds 60   # let k6 finish its setup (client onboarding) and warm up first
            switch ($scenario) {
                'kill' { & $script -Action kill-pods -Seconds 60 -Interval 8 -LogFile $log }
                'scale0' { & $script -Action scale-zero -Target $target -Seconds 30 -LogFile $log }
                'drain' { & $script -Action drain-node -Seconds 45 -LogFile $log }
            }
        }
        k6 run @k6env -e PROFILE=steady -e "DURATION=${Steady}s" -e VUS_STEADY=12 -e CLIENTS=12 --out "csv=$k6csv" --summary-export (Join-Path $out 'k6-summary.json') (Join-Path $root 'infra/load-tests/k6/load.js')
        Wait-Job $job -Timeout 300 | Out-Null; Receive-Job $job | Out-Null
    }
} finally {
    Stop-Job $sampler -ErrorAction SilentlyContinue; Remove-Job $sampler -Force -ErrorAction SilentlyContinue
    Step 'Restoring the rate limits'
    Set-Content -Path $patch -Encoding ascii -Value "{`"data`":{`"RATE_LIMIT_LOGIN_PER_MINUTE`":`"$oldLogin`",`"RATE_LIMIT_DEFAULT_PER_MINUTE`":`"$oldDefault`"}}"
    kubectl -n $Namespace patch cm riskpulse-config --type merge --patch-file $patch | Out-Null
    kubectl -n $Namespace rollout restart deploy/api-gateway | Out-Null
}

# k6 stores the setup() return value (tokens of the throw-away clients) in the summary: never keep it
$summaryFile = Join-Path $out 'k6-summary.json'
if (Test-Path $summaryFile) {
    $sum = Get-Content $summaryFile -Raw | ConvertFrom-Json
    $sum.PSObject.Properties.Remove('setup_data')
    $sum | ConvertTo-Json -Depth 20 | Set-Content -Path $summaryFile -Encoding utf8
}

Step 'Analysis'
python (Join-Path $root 'infra/load-tests/analyze.py') --k6 $k6csv --samples $samples --out (Join-Path $out 'phases.csv') --json (Join-Path $out 'summary.json')
Write-Host "Results in $out" -ForegroundColor Green
