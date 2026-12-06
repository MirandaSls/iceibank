# Print 12 (api-comprovante.png): segunda Lambda (consultar-comprovante) exposta pelo API Gateway.
. "$PSScriptRoot\comum.ps1"
Esperar-Saude; Esperar-Lider 2
Get-Date
Titulo 'Transferencia 1 -> 0 (valor 4)'
$r = Transferir 1 0 4; $r
$tx = TxId $r
Esperar-Comprovante $tx
Titulo "GET /comprovantes/$tx  (existe -> 200)"
Http "$API_COMPROVANTES/$tx"
$inexistente = [guid]::NewGuid().ToString()
Titulo "GET /comprovantes/$inexistente  (nao existe -> 404)"
Http "$API_COMPROVANTES/$inexistente"
Titulo 'GET /comprovantes/abc  (txId invalido -> 400)'
Http "$API_COMPROVANTES/abc"
Titulo 'Transferencia abortada tambem tem comprovante (resultado ABORT)'
$r2 = Transferir 0 1 999999; $r2
$tx2 = TxId $r2
Esperar-Comprovante $tx2
Http "$API_COMPROVANTES/$tx2"
