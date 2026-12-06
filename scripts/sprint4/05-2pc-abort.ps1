# Print 5 (2pc-abort.png): transferencias abortadas (saldo insuficiente e conta inexistente)
# sem efeito residual: saldos iguais e nenhuma reserva presa.
. "$PSScriptRoot\comum.ps1"
Esperar-Saude
Get-Date
Titulo 'Antes'
Conta 0; Conta 1
"soma = $(Soma)"
Titulo 'Saldo insuficiente: conta 0 -> conta 1, valor 999999'
Transferir 0 1 999999 1
Titulo 'Conta de destino inexistente: conta 0 -> conta 99 (no Sprint 2 o debito acontecia e o dinheiro sumia)'
Transferir 0 99 50 1
Titulo 'Depois (saldo e reservado iguais)'
Conta 0; Conta 1
"soma = $(Soma)"
Titulo 'docker compose logs (votos NAO e decisao ABORT)'
Logs agencia-2 '2PC_(INICIO|DECISAO_ABORT|CONCLUIDA)' '40s'
Logs agencia-0 '2PC_' '40s'
Logs agencia-1 '2PC_' '40s'
