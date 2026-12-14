param(
    [string]$BaseUrl = "http://localhost:18085",
    [Parameter(Mandatory = $true)][string]$InstanceId,
    [string]$DiagramOutPath = "C:\Temp\workflow-diagram.png"
)

if (-not $env:WF_TOKEN) {
    throw "Definir primero el JWT real de IAM LOCAL en `$env:WF_TOKEN."
}

$headers = @{ Authorization = "Bearer $env:WF_TOKEN" }

Write-Host "=== 1. Estado de Instancia (GET /instances/$InstanceId) ==="
(Invoke-RestMethod -Method Get -Uri "$BaseUrl/api/v1/workflows/instances/$InstanceId" -Headers $headers) | ConvertTo-Json -Depth 6

Write-Host "`n=== 2. Historial (GET /instances/$InstanceId/history) ==="
(Invoke-RestMethod -Method Get -Uri "$BaseUrl/api/v1/workflows/instances/$InstanceId/history" -Headers $headers) | ConvertTo-Json -Depth 5

Write-Host "`n=== 3. Diagrama PNG (GET /instances/$InstanceId/diagram) ==="
$parentDir = Split-Path -Parent $DiagramOutPath
if ($parentDir -and -not (Test-Path $parentDir)) { New-Item -ItemType Directory -Path $parentDir | Out-Null }
Invoke-WebRequest -UseBasicParsing -Uri "$BaseUrl/api/v1/workflows/instances/$InstanceId/diagram" -Headers $headers -OutFile $DiagramOutPath
Write-Host "Diagrama guardado en: $DiagramOutPath ($((Get-Item $DiagramOutPath).Length) bytes)"
