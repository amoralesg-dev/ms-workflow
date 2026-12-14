param(
    [string]$BaseUrl = "http://localhost:18085",
    [string]$ApplicationCode = "POLIZA_ELECTRONICA",
    [string]$ProcessKey = "EVALUACION_PROVEEDORES",
    [string]$BusinessKey = "MANUAL-S02-001",
    [string]$EntityType = "REQUISICION",
    [string]$EntityId = "99001",
    [string]$CostCenterCode = "9079",
    [string]$IdempotencyKey = ("IDEM-" + [guid]::NewGuid().ToString("N"))
)

if (-not $env:WF_TOKEN) {
    throw "Definir primero el JWT real de IAM LOCAL en `$env:WF_TOKEN."
}

$corrId = "manual-" + [guid]::NewGuid().ToString("N")
$headers = @{
    Authorization      = "Bearer $env:WF_TOKEN"
    "X-Correlation-Id" = $corrId
}

$payload = @{
    applicationCode      = $ApplicationCode
    processDefinitionKey = $ProcessKey
    businessKey          = $BusinessKey
    businessEntityType   = $EntityType
    businessEntityId     = $EntityId
    costCenterCode       = $CostCenterCode
    idempotencyKey       = $IdempotencyKey
    variables            = @{}
} | ConvertTo-Json -Depth 5

Write-Host "POST $BaseUrl/api/v1/workflows/instances (X-Correlation-Id: $corrId)"
$res = Invoke-RestMethod -Method Post -Uri "$BaseUrl/api/v1/workflows/instances" -Headers $headers -ContentType "application/json" -Body $payload
$res | ConvertTo-Json -Depth 6
