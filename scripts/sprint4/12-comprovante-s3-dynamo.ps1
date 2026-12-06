# Print 11 (comprovante-s3-dynamo.png): transferencia -> SNS -> SQS -> Lambda gerar-comprovante
# -> objeto no S3 + item no DynamoDB.
. "$PSScriptRoot\comum.ps1"
Esperar-Saude; Esperar-Lider 2
Get-Date
Titulo 'Transferencia 0 -> 1 (valor 15)'
$r = Transferir 0 1 15; $r
$tx = TxId $r
Esperar-Comprovante $tx
Titulo 'Log da coordenadora (agencia-2): evento publicado no SNS'
Linhas-Eventos 2 $tx | Where-Object { $_ -match 'NUVEM_' }
Titulo "S3: s3://iceibank-comprovantes/comprovantes/$tx.json"
AwsLocal s3, ls, s3://iceibank-comprovantes/comprovantes/ | Select-String $tx | ForEach-Object Line
AwsLocal s3, cp, "s3://iceibank-comprovantes/comprovantes/$tx.json", -
''
Titulo 'DynamoDB: tabela comprovantes, chave txId'
# scan + filtro no PowerShell: o PS 5.1 corta as aspas de um --key JSON passado a um executavel.
$itens = ((AwsLocal dynamodb, scan, --table-name, comprovantes, --output, json) -join "`n" | ConvertFrom-Json).Items
"itens na tabela: $(@($itens).Count); o desta transferencia:"
($itens | Where-Object { $_.txId.S -eq $tx }).PSObject.Properties | ForEach-Object { '  {0,-10} {1}' -f $_.Name, @($_.Value.PSObject.Properties)[0].Value }
