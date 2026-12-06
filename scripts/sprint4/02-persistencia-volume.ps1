# Print 2 (persistencia-volume.png): agencia reiniciada mantendo o saldo (estado no volume /dados).
. "$PSScriptRoot\comum.ps1"
Get-Date
Titulo 'Antes do restart'
Conta 0
Titulo 'docker compose restart agencia-0'
docker compose restart agencia-0
Esperar-Saude @(0)
Get-Date
Titulo 'Depois do restart (estado relido de /dados/estado-agencia-0.json)'
Conta 0
docker compose exec agencia-0 ls -l /dados
