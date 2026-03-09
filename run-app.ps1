Param(
    [switch]$InstallDependencies
)

$ErrorActionPreference = "Stop"

$root = Split-Path -Parent $MyInvocation.MyCommand.Path

Write-Host "Project root: $root"

if ($InstallDependencies) {
    Write-Host "Installing frontend dependencies (npm install)..." -ForegroundColor Cyan
    Push-Location "$root\frontend"
    try {
        npm install
    } finally {
        Pop-Location
    }
}

Write-Host "Starting backend (Spring Boot with Maven wrapper)..." -ForegroundColor Green
Start-Job -Name "backend" -ScriptBlock {
    Set-Location "$using:root\backend\teacher-helper"
    ./mvnw spring-boot:run
}

Write-Host "Starting frontend (Vite dev server)..." -ForegroundColor Green
Start-Job -Name "frontend" -ScriptBlock {
    Set-Location "$using:root\frontend"
    npm run dev
}

Write-Host ""
Write-Host "Frontend and backend are starting in background jobs." -ForegroundColor Yellow
Write-Host "Use 'Get-Job' to see status, 'Receive-Job -Name backend/frontend' to view logs," -ForegroundColor Yellow
Write-Host "and 'Stop-Job -Name backend,frontend' to stop them." -ForegroundColor Yellow

