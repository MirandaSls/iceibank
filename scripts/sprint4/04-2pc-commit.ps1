# Print 4 (2pc-commit.png): transferencia entre agencias pedida a uma agencia NAO lider (0);
# a lider (2) coordena as duas fases. Logs filtrados mostram fase 1, decisao e fase 2.
. "$PSScriptRoot\comum.ps1"
Esperar-Saude
Get-Date
Titulo 'Antes'
Conta 0; Conta 1
Titulo 'POST /transferencias na Agencia 0: conta 0 -> conta 1, valor 100'
Transferir 0 1 100 0
Titulo 'Depois'
Conta 0; Conta 1
Titulo 'docker compose logs agencia-2 (lider = coordenadora)'
Logs agencia-2 '2PC_' '40s'
Titulo 'docker compose logs agencia-0 e agencia-1 (participantes)'
Logs agencia-0 '2PC_' '40s'
Logs agencia-1 '2PC_' '40s'
