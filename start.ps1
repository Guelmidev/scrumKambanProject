# Script de arranque rapido para Agile Organizer (Windows PowerShell)
# Levanta PostgreSQL (Docker), Backend (Spring Boot dev,demo) y Frontend (Vite)

$ErrorActionPreference = "Stop"
$Root = $PSScriptRoot

Write-Host "=== Agile Organizer - Inicio rapido ===" -ForegroundColor Cyan

# 1. Comprobar / iniciar Docker Desktop
docker info --format '{{.ServerVersion}}' 2>$null | Out-Null
if ($LASTEXITCODE -ne 0) {
    $dockerExe = "C:\Program Files\Docker\Docker\Docker Desktop.exe"
    if (Test-Path $dockerExe) {
        Write-Host "[1/4] Iniciando Docker Desktop..." -ForegroundColor Yellow
        Start-Process $dockerExe
        $ready = $false
        for ($i = 0; $i -lt 30; $i++) {
            Start-Sleep -Seconds 2
            docker info --format '{{.ServerVersion}}' 2>$null | Out-Null
            if ($LASTEXITCODE -eq 0) { $ready = $true; break }
        }
        if (-not $ready) {
            Write-Host "ERROR: Docker Desktop no respondio a tiempo. Abrelo manualmente y vuelve a ejecutar .\start.ps1" -ForegroundColor Red
            exit 1
        }
    } else {
        Write-Host "ERROR: Docker no esta en ejecucion y no se encontro Docker Desktop." -ForegroundColor Red
        exit 1
    }
}
Write-Host "[1/4] Docker activo." -ForegroundColor Green

# 2. Levantar PostgreSQL con Docker Compose
Write-Host "[2/4] Levantando PostgreSQL (docker compose up -d)..." -ForegroundColor Yellow
Push-Location $Root
try {
    docker compose up -d
    if ($LASTEXITCODE -ne 0) { throw "docker compose up -d fallo." }

    $healthy = $false
    for ($i = 0; $i -lt 25; $i++) {
        $st = docker inspect --format '{{.State.Health.Status}}' agile-organizer-postgres 2>$null
        if ($st -eq "healthy") { $healthy = $true; break }
        Start-Sleep -Seconds 2
    }
    if (-not $healthy) {
        throw "PostgreSQL no alcanzo el estado 'healthy'."
    }
} finally {
    Pop-Location
}
Write-Host "[2/4] PostgreSQL listo y saludable en localhost:5432." -ForegroundColor Green

# 3. Localizar Maven (PATH o cache de Maven Wrapper)
$mvnCmd = (Get-Command mvn -ErrorAction SilentlyContinue).Source
if (-not $mvnCmd) {
    $mvnCmd = Get-ChildItem -Path "$env:USERPROFILE\.m2\wrapper\dists" -Filter "mvn.cmd" -Recurse -ErrorAction SilentlyContinue |
        Sort-Object FullName -Descending |
        Select-Object -First 1 -ExpandProperty FullName
}
if (-not $mvnCmd) {
    Write-Host "ERROR: No se encontro Maven (mvn) en PATH ni en ~/.m2/wrapper/dists." -ForegroundColor Red
    exit 1
}

# 4. Lanzar Backend y Frontend en ventanas separadas
Write-Host "[3/4] Iniciando Backend (Spring Boot, perfiles dev,demo) en una nueva ventana..." -ForegroundColor Yellow
$backendDir = Join-Path $Root "backend"
$backendCmd = "Set-Location '$backendDir'; & '$mvnCmd' spring-boot:run '-Dspring-boot.run.profiles=dev,demo'"
Start-Process powershell -ArgumentList "-NoExit", "-Command", $backendCmd

Write-Host "[4/4] Iniciando Frontend (Vite) en una nueva ventana..." -ForegroundColor Yellow
$frontendDir = Join-Path $Root "frontend"
$frontendCmd = "Set-Location '$frontendDir'; if (-not (Test-Path 'node_modules')) { npm install }; npm run dev"
Start-Process powershell -ArgumentList "-NoExit", "-Command", $frontendCmd

# Esperar a que el backend responda /api/health
Write-Host "Esperando a que el backend este listo (http://localhost:8080/api/health)..." -ForegroundColor DarkGray
$beUp = $false
for ($i = 0; $i -lt 45; $i++) {
    try {
        $h = Invoke-RestMethod -Uri "http://localhost:8080/api/health" -TimeoutSec 2 -ErrorAction Stop
        if ($h.status -eq "UP") { $beUp = $true; break }
    } catch {}
    Start-Sleep -Seconds 2
}

Write-Host ""
if ($beUp) {
    Write-Host "Todo listo!" -ForegroundColor Green
    Write-Host "  Frontend: http://localhost:5173" -ForegroundColor Cyan
    Write-Host "  Backend:  http://localhost:8080" -ForegroundColor Cyan
    Write-Host "  Demo login: owner@demo.local / demo1234" -ForegroundColor DarkGray
    Start-Process "http://localhost:5173"
} else {
    Write-Host "Las ventanas fueron lanzadas, pero el backend tardo mas de lo esperado. Revisa la ventana del backend." -ForegroundColor Yellow
}
