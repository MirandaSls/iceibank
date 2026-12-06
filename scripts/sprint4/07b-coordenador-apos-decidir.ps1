# Cenario 4 da Parte D (coordenador-apos-decidir.png): a lider grava COMMIT e cai antes da fase 2.
# O cliente recebe 503 (resultado incerto), mas ao voltar a lider reentrega o COMMIT.
. "$PSScriptRoot\comum.ps1"
Esperar-Saude; Esperar-Lider 2
Get-Date
Titulo 'Antes'
Conta 0; Conta 1; "soma = $(Soma)"

Titulo 'Cenario 4: FALHA_2PC_2=coordenador-apos-decidir e transferencia 0 -> 1 (valor 10)'
Ativar-Falha 2 'coordenador-apos-decidir'
Transferir 0 1 10
$tx = Ultima-Tx
Start-Sleep 2
Estado-Docker agencia-2
Esperar-Saude
Esperar-Evento 1 '2PC_COMMIT_APLICADO' $tx | Out-Null
Esperar-Evento 2 '2PC_CONCLUIDA' $tx | Out-Null
Estado-Docker agencia-2
Titulo "Linha do tempo de $tx"
Eventos-Tx $tx
Titulo 'Depois: COMMIT aplicado nas duas pontas, soma constante'
Conta 0; Conta 1; "soma = $(Soma)"
Desativar-Falhas
