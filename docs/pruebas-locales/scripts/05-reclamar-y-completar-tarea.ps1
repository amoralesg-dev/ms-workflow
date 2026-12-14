param(
    [string]$BaseUrl = "http://localhost:18085",
    [Parameter(Mandatory = $true)][string]$TaskId,
    [ValidateSet("COMPLETE", "APPROVE", "REJECT", "RETURN")][string]$Action = "COMPLETE",
    [string]$Comment = "Ejecucion manual controlada S02",
    [switch]$ClaimFirst,
    [string]$IdempotencyKey = ("IDEM-ACT-" + [guid]::NewGuid().ToString("N"))
)

if (-not $env:WF_TOKEN) {
    throw "Definir primero el JWT real de IAM LOCAL en `$env:WF_TOKEN."
}

$headers = @{ Authorization = "Bearer $env:WF_TOKEN" }

if ($ClaimFirst.IsPresent) {
    Write-Host "POST $BaseUrl/api/v1/workflows/tasks/$TaskId/claim"
    $claimRes = Invoke-RestMethod -Method Post -Uri "$BaseUrl/api/v1/workflows/tasks/$TaskId/claim" -Headers $headers
    $claimRes | ConvertTo-Json -Depth 5
}

$payload = @{
    action         = $Action
    comment        = $Comment
    idempotencyKey = $IdempotencyKey
    variables      = @{}
} | ConvertTo-Json -Depth 5

Write-Host "`nPOST $BaseUrl/api/v1/workflows/tasks/$TaskId/complete (action=$Action)"
$compRes = Invoke-RestMethod -Method Post -Uri "$BaseUrl/api/v1/workflows/tasks/$TaskId/complete" -Headers $headers -ContentType "application/json" -Body $payload
$compRes | ConvertTo-Json -Depth 6
