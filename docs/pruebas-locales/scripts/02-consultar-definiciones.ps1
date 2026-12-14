param(
    [string]$BaseUrl = "http://localhost:18085",
    [string]$ApplicationCode = "POLIZA_ELECTRONICA",
    [switch]$AllVersions
)

if (-not $env:WF_TOKEN) {
    throw "Definir primero el JWT real de IAM LOCAL en `$env:WF_TOKEN."
}

$headers = @{ Authorization = "Bearer $env:WF_TOKEN" }
$uri = "$BaseUrl/api/v1/workflows/definitions?applicationCode=$ApplicationCode&allVersions=$($AllVersions.IsPresent.ToString().ToLower())"

Write-Host "GET $uri"
$res = Invoke-RestMethod -Method Get -Uri $uri -Headers $headers
$res | ConvertTo-Json -Depth 5
