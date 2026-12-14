param(
    [string]$BaseUrl = "http://localhost:18085",
    [string]$IamJwksUrl = "http://localhost:8083/employee-portal/oauth2/jwks"
)

Write-Host "1. Verificando contenedor MySQL local (rasinniDB)..."
docker ps --filter "name=rasinniDB" --format "table {{.Names}}\t{{.Status}}\t{{.Ports}}"

Write-Host "`n2. Verificando /actuator/health en $BaseUrl..."
$health = Invoke-RestMethod -Method Get -Uri "$BaseUrl/actuator/health"
$health | ConvertTo-Json -Depth 5

Write-Host "`n3. Verificando disponibilidad de Swagger UI..."
$sw = Invoke-WebRequest -UseBasicParsing -Uri "$BaseUrl/swagger-ui/index.html"
Write-Host "Swagger UI HTTP Status: $($sw.StatusCode)"

Write-Host "`n4. Verificando JWKS de IAM LOCAL ($IamJwksUrl)..."
try {
    $jwks = Invoke-WebRequest -UseBasicParsing -Uri $IamJwksUrl -TimeoutSec 5
    Write-Host "IAM LOCAL JWKS HTTP Status: $($jwks.StatusCode)"
} catch {
    Write-Warning "IAM LOCAL no responde en $IamJwksUrl. Iniciar Portal de Empleados antes de las pruebas con JWT real."
}
