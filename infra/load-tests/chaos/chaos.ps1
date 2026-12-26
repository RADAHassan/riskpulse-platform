<#
.SYNOPSIS
  Chaos actions against the riskpulse namespace (used by scripts/run-experiment.ps1 while k6 keeps the platform busy).
.EXAMPLE
  chaos.ps1 -Action kill-pods -Seconds 60 -Interval 8      # kill a random application pod every 8 s for 60 s
  chaos.ps1 -Action scale-zero -Target risk-service -Seconds 30   # 0 replicas for 30 s, then restore
  chaos.ps1 -Action drain-node -Seconds 45                  # drain one worker, then uncordon
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory)][ValidateSet('kill-pods', 'scale-zero', 'drain-node')][string]$Action,
    [string]$Target = 'risk-service',
    [int]$Seconds = 60,
    [int]$Interval = 8,
    [string]$Namespace = 'riskpulse',
    [string]$LogFile = ''
)

$ErrorActionPreference = 'Continue'
# runs inside Start-Job too: make sure kubectl is on the PATH
$env:Path = [Environment]::GetEnvironmentVariable('Path', 'Machine') + ';' + [Environment]::GetEnvironmentVariable('Path', 'User')
function Log($m) { $line = "{0:o} {1}" -f (Get-Date).ToUniversalTime(), $m; Write-Host $line; if ($LogFile) { Add-Content -Path $LogFile -Value $line } }
$stateful = 'postgres', 'mlflow'

switch ($Action) {
    'kill-pods' {
        $end = (Get-Date).AddSeconds($Seconds)
        while ((Get-Date) -lt $end) {
            $pods = @(kubectl -n $Namespace get pods --field-selector=status.phase=Running -o name |
                Where-Object { $_ -and $_ -notmatch '/(postgres|mlflow|mlops-pipeline)' })
            if ($pods.Count -eq 0) { Log 'no pod to kill'; Start-Sleep -Seconds $Interval; continue }
            $victim = ($pods | Get-Random) -replace '^pod/', ''
            Log "KILL pod $victim"
            kubectl -n $Namespace delete pod $victim --grace-period=0 --force 2>&1 | Out-Null
            Start-Sleep -Seconds $Interval
        }
    }
    'scale-zero' {
        $before = kubectl -n $Namespace get deploy $Target -o jsonpath='{.spec.replicas}'
        Log "SCALE $Target $before -> 0"
        kubectl -n $Namespace scale deploy $Target --replicas=0 | Out-Null
        Start-Sleep -Seconds $Seconds
        Log "RESTORE $Target -> $before"
        kubectl -n $Namespace scale deploy $Target --replicas=$before | Out-Null
        kubectl -n $Namespace rollout status deploy/$Target --timeout=300s | Out-Null
        Log "READY $Target"
    }
    'drain-node' {
        $node = (kubectl get nodes -l '!node-role.kubernetes.io/control-plane' -o jsonpath='{.items[0].metadata.name}')
        Log "DRAIN $node"
        kubectl drain $node --ignore-daemonsets --delete-emptydir-data --force --timeout=120s 2>&1 | Out-Null
        Start-Sleep -Seconds $Seconds
        Log "UNCORDON $node"
        kubectl uncordon $node | Out-Null
    }
}
