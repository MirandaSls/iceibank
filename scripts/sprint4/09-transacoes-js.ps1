# Print 9 (transacoes-js.png): script de observabilidade da Parte E depois de um COMMIT.
. "$PSScriptRoot\comum.ps1"
Esperar-Saude; Esperar-Lider 2
Get-Date
Titulo 'Transferencia 1 -> 0 (valor 5)'
Transferir 1 0 5
Titulo 'node transacoes.js  (TOKEN_INTERNO lido do .env)'
Set-Location (Join-Path $raiz '01-backend-agencias')
$env:ULTIMAS = 4; "`$env:ULTIMAS = 4  (so as 4 mais recentes de cada lista)"
node transacoes.js
