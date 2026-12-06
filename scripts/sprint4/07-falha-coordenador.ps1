# Print 7 (falha-coordenador.png) - cenarios 3 e 4 da Parte D.
# Cenario 3: lider cai ANTES de gravar a decisao -> ao voltar, aborto presumido; reservas liberadas.
. "$PSScriptRoot\comum.ps1"
Esperar-Saude; Esperar-Lider 2
Get-Date
Titulo 'Antes'
Conta 0; Conta 1; "soma = $(Soma)"

Titulo 'Cenario 3: FALHA_2PC_2=coordenador-antes-de-decidir e transferencia 0 -> 1 (valor 10)'
Ativar-Falha 2 'coordenador-antes-de-decidir'
Transferir 0 1 10
$tx = Ultima-Tx
Conta 0
Start-Sleep 2
Estado-Docker agencia-2
Esperar-Saude
Esperar-Evento 0 '2PC_ABORT_APLICADO' $tx | Out-Null
Estado-Docker agencia-2
Titulo "Linha do tempo de $tx"
Eventos-Tx $tx
Titulo 'Depois: reserva liberada, saldos iguais, soma constante'
Conta 0; Conta 1; "soma = $(Soma)"
Desativar-Falhas
