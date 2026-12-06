# Print 8 (bloqueio.png) - cenario 5 da Parte D: o bloqueio do 2PC.
# A lider cai antes de decidir e FICA fora (docker compose stop). Os participantes votaram SIM:
# nao podem decidir sozinhos, a reserva fica presa e o dinheiro reservado nao pode ser sacado.
. "$PSScriptRoot\comum.ps1"
Esperar-Saude; Esperar-Lider 2
Get-Date
Titulo 'Antes'
Conta 0; Conta 1; "soma = $(Soma)"

Titulo 'FALHA_2PC_2=coordenador-antes-de-decidir, sem reinicio automatico (docker update --restart=no)'
Ativar-Falha 2 'coordenador-antes-de-decidir'
Compose ps, -q, agencia-2 | ForEach-Object { docker update --restart=no $_ } | Out-Null
Titulo 'Transferencia 0 -> 1 (valor 10): a lider cai depois dos votos SIM e fica fora'
Transferir 0 1 10
Start-Sleep 2
Estado-Docker agencia-2
$tx = Ultima-Tx
Esperar-Evento 0 '2PC_BLOQUEADA_AGUARDANDO_COORDENADOR' $tx | Out-Null

Titulo 'Bloqueado: reserva presa na conta 0'
Conta 0
$disp = (Invoke-RestMethod -Uri "$(Url 0)/contas/0" -Headers $a).disponivel
"saque do saldo inteiro (inclui os 10 reservados), valor $($disp + 10):"
Chamar 'POST' "$(Url 0)/contas/0/sacar" $a "{`"valor`":$($disp + 10)}"
Titulo 'node transacoes.js (PREPARADO em duvida nas agencias 0 e 1)'
Push-Location (Join-Path $raiz '01-backend-agencias'); node transacoes.js 2>&1 | Select-String '=== |lider=|PREPARADO' | ForEach-Object Line; Pop-Location

Titulo 'docker compose start agencia-2: a lider volta, presume ABORT e o bloqueio acaba'
Compose start, agencia-2 | Out-Null
Esperar-Saude
Esperar-Evento 0 '2PC_ABORT_APLICADO' $tx | Out-Null
Eventos-Tx $tx
Conta 0; Conta 1; "soma = $(Soma)"
Desativar-Falhas
