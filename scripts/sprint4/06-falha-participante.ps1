# Print 6 (falha-participante.png) - cenarios 1 e 2 da Parte D.
# Cenario 1: participante (Agencia 1) parado antes da transferencia -> voto NAO por timeout, ABORT.
# Cenario 2: participante cai DEPOIS de votar SIM (FALHA_2PC_1=participante-apos-votar); volta
#            sozinho (restart: on-failure), acha a promessa no disco e resolve consultando a lider.
. "$PSScriptRoot\comum.ps1"
Esperar-Saude; Esperar-Lider 2
Get-Date
Titulo 'Antes'
Conta 0; Conta 1; "soma = $(Soma)"

Titulo 'Cenario 1: docker compose stop agencia-1 e transferencia 0 -> 1 (valor 10)'
Compose stop, agencia-1 | Out-Null
Estado-Docker agencia-1
$r1 = Transferir 0 1 10; $r1
Compose start, agencia-1 | Out-Null
Esperar-Saude; Esperar-Lider 2
Conta 0; Conta 1; "soma = $(Soma)"

Titulo 'Cenario 2: FALHA_2PC_1=participante-apos-votar e transferencia 0 -> 1 (valor 10)'
Ativar-Falha 1 'participante-apos-votar'
$r2 = Transferir 0 1 10; $r2
$tx = TxId $r2
Start-Sleep 3
Estado-Docker agencia-1
Esperar-Saude
Esperar-Evento 1 '2PC_ABORT_APLICADO' $tx | Out-Null
Estado-Docker agencia-1
Titulo "Linha do tempo de $tx (logs das 3 agencias)"
Eventos-Tx $tx
Titulo 'Depois: saldos iguais, nenhuma reserva presa, soma constante'
Conta 0; Conta 1; "soma = $(Soma)"
Desativar-Falhas
