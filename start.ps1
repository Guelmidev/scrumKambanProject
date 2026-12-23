# Script de arranque rapido para Agile Organizer (Windows PowerShell 5.1+)
# Levanta PostgreSQL (Docker), Backend (Spring Boot dev,demo) y Frontend (Vite)

$ErrorActionPreference = "Stop"
$Root = $PSScriptRoot

function Test-DockerReady {
    $prev = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        docker info --format '{{.ServerVersion}}' 2>$null | Out-Null
        return ($LASTEXITCODE -eq 0)
    } catch {
        return $false
    } finally {
        $ErrorActionPreference = $prev
    }
}

function Test-BackendUp {
    try {
        $h = Invoke-RestMethod -Uri "http://localhost:8080/api/health" -TimeoutSec 2 -ErrorAction Stop
        return ($h.status -eq "UP")
    } catch {
        return $false
    }
}

function Test-FrontendUp {
    try {
        $r = Invoke-WebRequest -Uri "http://localhost:5173" -UseBasicParsing -TimeoutSec 2 -ErrorAction Stop
        return ($r.StatusCode -eq 200)
    } catch {
        return $false
    }
}

function Start-PsWindow {
    param(
        [Parameter(Mandatory = $true)][string]$Title,
        [Parameter(Mandatory = $true)][string]$Script
    )
    $safeTitle = $Title.Replace("'", "''")
    $fullScript = "`$Host.UI.RawUI.WindowTitle = '$safeTitle'`r`n$Script"
    $encoded = [Convert]::ToBase64String([System.Text.Encoding]::Unicode.GetBytes($fullScript))
    Start-Process powershell -ArgumentList "-NoExit", "-EncodedCommand", $encoded | Out-Null
}

Write-Host "=== Agile Organizer - Inicio rapido ===" -ForegroundColor Cyan

# 1. Comprobar / iniciar Docker Desktop
if (-not (Test-DockerReady)) {
    $dockerExe = "C:\Program Files\Docker\Docker\Docker Desktop.exe"
    if (Test-Path $dockerExe) {
        Write-Host "[1/4] Iniciando Docker Desktop..." -ForegroundColor Yellow
        Start-Process $dockerExe
        $ready = $false
        for ($i = 1; $i -le 60; $i++) {
            Start-Sleep -Seconds 2
            if (Test-DockerReady) { $ready = $true; break }
            if ($i % 5 -eq 0) {
                Write-Host "      Esperando a Docker Desktop ($($i * 2)s/120s)..." -ForegroundColor DarkGray
            }
        }
        if (-not $ready) {
            Write-Host "ERROR: Docker Desktop no respondio a tiempo (120s). Abrelo manualmente y vuelve a ejecutar .\start.ps1" -ForegroundColor Red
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
$prevEap = $ErrorActionPreference
try {
    $ErrorActionPreference = "Continue"
    docker compose up -d
    if ($LASTEXITCODE -ne 0) { throw "docker compose up -d fallo (codigo $LASTEXITCODE)." }

    $healthy = $false
    for ($i = 1; $i -le 30; $i++) {
        $st = docker inspect --format '{{.State.Health.Status}}' agile-organizer-postgres 2>$null
        if ($LASTEXITCODE -eq 0 -and $st -eq "healthy") { $healthy = $true; break }
        Start-Sleep -Seconds 2
    }
    if (-not $healthy) {
        throw "PostgreSQL no alcanzo el estado 'healthy' a tiempo."
    }
} finally {
    $ErrorActionPreference = $prevEap
    Pop-Location
}
Write-Host "[2/4] PostgreSQL listo y saludable en localhost:5432." -ForegroundColor Green

# 3. Comprobar Java, npm y localizar Maven (mvnw.cmd -> PATH -> ~/.m2/wrapper/dists)
if (-not (Get-Command java -ErrorAction SilentlyContinue)) {
    Write-Host "ERROR: No se encontro 'java' en PATH. Instala JDK 21+ y configura JAVA_HOME/PATH." -ForegroundColor Red
    exit 1
}
if (-not (Get-Command npm -ErrorAction SilentlyContinue)) {
    Write-Host "ERROR: No se encontro 'npm' en PATH. Instala Node.js LTS." -ForegroundColor Red
    exit 1
}

$backendDir = Join-Path $Root "backend"
$mvnwPath = Join-Path $backendDir "mvnw.cmd"
$mvnCmd = $null

if (Test-Path $mvnwPath) {
    $mvnCmd = $mvnwPath
} else {
    $mvnInPath = Get-Command mvn -ErrorAction SilentlyContinue
    if ($mvnInPath) {
        $mvnCmd = $mvnInPath.Source
    } else {
        $candidates = Get-ChildItem -Path "$env:USERPROFILE\.m2\wrapper\dists" -Filter "mvn.cmd" -Recurse -ErrorAction SilentlyContinue
        if ($candidates) {
            $mvnCmd = $candidates |
                Sort-Object -Property @{
                    Expression = {
                        if ($_.FullName -match 'apache-maven-(\d+\.\d+\.\d+)') {
                            [version]$Matches[1]
                        } else {
                            [version]"0.0.0"
                        }
                    }
                    Descending = $true
                }, @{
                    Expression = { $_.FullName }
                    Descending = $true
                } |
                Select-Object -First 1 -ExpandProperty FullName
        }
    }
}

if (-not $mvnCmd) {
    Write-Host "ERROR: No se encontro Maven (mvnw.cmd, mvn en PATH ni ~/.m2/wrapper/dists)." -ForegroundColor Red
    exit 1
}
Write-Host "      Maven seleccionado: $mvnCmd" -ForegroundColor DarkGray

# 4. Lanzar Backend y Frontend en ventanas separadas (si no estan ya activos)
$safeBackendDir = $backendDir.Replace("'", "''")
$safeMvnCmd = $mvnCmd.Replace("'", "''")

if (Test-BackendUp) {
    Write-Host "[3/4] Backend ya estaba activo en http://localhost:8080." -ForegroundColor Green
} else {
    Write-Host "[3/4] Iniciando Backend (Spring Boot, perfiles dev,demo) en una nueva ventana..." -ForegroundColor Yellow
    $backendScript = @"
Set-Location '$safeBackendDir'
`$env:SPRING_PROFILES_ACTIVE = 'dev,demo'
& '$safeMvnCmd' spring-boot:run '-Dspring-boot.run.profiles=dev,demo'
"@
    Start-PsWindow -Title "Agile Organizer - Backend" -Script $backendScript
}

$frontendDir = Join-Path $Root "frontend"
$safeFrontendDir = $frontendDir.Replace("'", "''")

if (Test-FrontendUp) {
    Write-Host "[4/4] Frontend ya estaba activo en http://localhost:5173." -ForegroundColor Green
} else {
    Write-Host "[4/4] Iniciando Frontend (Vite) en una nueva ventana..." -ForegroundColor Yellow
    $frontendScript = @"
Set-Location '$safeFrontendDir'
if (-not (Test-Path 'node_modules')) { npm install }
npm run dev
"@
    Start-PsWindow -Title "Agile Organizer - Frontend" -Script $frontendScript
}

# Esperar a que Backend y Frontend respondan
Write-Host "Esperando a que el backend este listo (http://localhost:8080/api/health)..." -ForegroundColor DarkGray
$beUp = $false
for ($i = 1; $i -le 60; $i++) {
    if (Test-BackendUp) { $beUp = $true; break }
    Start-Sleep -Seconds 2
}

Write-Host "Esperando a que el frontend este listo (http://localhost:5173)..." -ForegroundColor DarkGray
$feUp = $false
for ($i = 1; $i -le 30; $i++) {
    if (Test-FrontendUp) { $feUp = $true; break }
    Start-Sleep -Seconds 2
}

Write-Host ""
if ($beUp -and $feUp) {
    Write-Host "Todo listo!" -ForegroundColor Green
    Write-Host "  Frontend:   http://localhost:5173" -ForegroundColor Cyan
    Write-Host "  Backend:    http://localhost:8080" -ForegroundColor Cyan
    Write-Host "  Demo login: owner@demo.local / demo1234" -ForegroundColor DarkGray
    Start-Process "http://localhost:5173"
} else {
    if (-not $beUp) {
        Write-Host "AVISO: El backend no respondio en http://localhost:8080/api/health tras 120s. Revisa la ventana 'Agile Organizer - Backend'." -ForegroundColor Yellow
    }
    if (-not $feUp) {
        Write-Host "AVISO: El frontend no respondio en http://localhost:5173 tras 60s. Revisa la ventana 'Agile Organizer - Frontend'." -ForegroundColor Yellow
    }
}
