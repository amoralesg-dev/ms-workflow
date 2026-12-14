param(
    [string]$BaseUrl = "http://localhost:18085",
    [string]$ApplicationCode = "POLIZA_ELECTRONICA",
    [switch]$UnreadOnly
)

if (-not $env:WF_TOKEN) {
    throw "Definir primero el JWT real de IAM LOCAL en `$env:WF_TOKEN."
}

$headers = @{ Authorization = "Bearer $env:WF_TOKEN" }

Write-Host "=== 1. Resumen (GET /tasks/my-tasks/summary) ==="
(Invoke-RestMethod -Method Get -Uri "$BaseUrl/api/v1/workflows/tasks/my-tasks/summary" -Headers $headers) | ConvertTo-Json -Depth 5

Write-Host "`n=== 2. Mis Tareas (GET /tasks/my-tasks) ==="
(Invoke-RestMethod -Method Get -Uri "$BaseUrl/api/v1/workflows/tasks/my-tasks?applicationCode=$ApplicationCode&page=0&size=20" -Headers $headers) | ConvertTo-Json -Depth 5

Write-Host "`n=== 3. Mis Notificaciones (GET /notifications) ==="
$u = $UnreadOnly.IsPresent.ToString().ToLower()
(Invoke-RestMethod -Method Get -Uri "$BaseUrl/api/v1/workflows/notifications?unreadOnly=$u&applicationCode=$ApplicationCode&page=0&size=20" -Headers $headers) | ConvertTo-Json -Depth 5
