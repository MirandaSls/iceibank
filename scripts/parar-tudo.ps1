# ICEIBank - encerra as 3 agencias e o servidor do frontend abertos por iniciar-tudo.ps1.
# Sprint 4: tambem para os containers do docker compose (os volumes, e portanto as contas, ficam).

$agencias = Get-CimInstance Win32_Process -Filter "Name = 'java.exe'" |
    Where-Object { $_.CommandLine -like '*iceibank-agencia*' }
foreach ($p in $agencias) {
    Stop-Process -Id $p.ProcessId -Force
    Write-Host "Agencia encerrada (PID $($p.ProcessId))" -ForegroundColor Green
}

$frontend = Get-CimInstance Win32_Process -Filter "Name = 'powershell.exe'" |
    Where-Object { $_.CommandLine -like '*servidor-frontend.ps1*' }
foreach ($p in $frontend) {
    Stop-Process -Id $p.ProcessId -Force
    Write-Host "Servidor do frontend encerrado (PID $($p.ProcessId))" -ForegroundColor Green
}

$containers = @()
if (Get-Command docker -ErrorAction SilentlyContinue) {
    $raiz = Split-Path -Parent $PSScriptRoot
    $containers = docker compose -f (Join-Path $raiz 'docker-compose.yml') --profile nuvem ps -q 2>$null
    if ($containers) {
        docker compose -f (Join-Path $raiz 'docker-compose.yml') --profile nuvem down
        Write-Host 'Containers do Sprint 4 encerrados (volumes preservados).' -ForegroundColor Green
    }
}

if (-not $agencias -and -not $frontend -and -not $containers) {
    Write-Host 'Nada do ICEIBank estava rodando.' -ForegroundColor Yellow
}
