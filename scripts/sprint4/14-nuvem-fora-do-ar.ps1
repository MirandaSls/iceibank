# Print 13 (nuvem-fora-do-ar.png): com o LocalStack parado a transferencia conclui normalmente;
# so o comprovante nao sai (NUVEM_PUBLICACAO_FALHOU no log).
. "$PSScriptRoot\comum.ps1"
Esperar-Saude; Esperar-Lider 2
Get-Date
Titulo 'docker compose stop localstack'
Compose stop, localstack | Out-Null
Compose ps, -a, --format, 'table {{.Service}}\t{{.Status}}'
Titulo 'Antes'
Conta 0; Conta 1; "soma = $(Soma)"
Titulo 'Transferencia 0 -> 1 (valor 9) com a nuvem fora do ar'
$t = Measure-Command { $script:r = Transferir 0 1 9 }
$r
'tempo de resposta: {0:N0} ms' -f $t.TotalMilliseconds
$tx = TxId $r
Start-Sleep 4
Titulo 'Log da coordenadora: COMMIT concluido e a publicacao falhou sem afetar a transferencia'
Eventos-Tx $tx | Select-String 'DECISAO_COMMIT|CONCLUIDA|NUVEM_' | ForEach-Object Line
Titulo 'Depois'
Conta 0; Conta 1; "soma = $(Soma)"
Titulo 'API de comprovantes (LocalStack parado)'
Http "$API_COMPROVANTES/$tx"
