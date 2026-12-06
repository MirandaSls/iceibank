# Print 10 (localstack-saude.png): LocalStack no ar e os recursos criados pelo localstack/init.sh.
. "$PSScriptRoot\comum.ps1"
Get-Date
Titulo 'GET http://localhost:4566/_localstack/health (servicos usados na Parte F)'
$saude = Invoke-RestMethod 'http://localhost:4566/_localstack/health'
'edicao: {0}  versao: {1}' -f $saude.edition, $saude.version
foreach ($s in 'sns', 'sqs', 'lambda', 's3', 'dynamodb', 'apigateway', 'iam') { '  {0,-11} {1}' -f $s, $saude.services.$s }
Titulo 'Recursos criados pelo init.sh'
AwsLocal sns, list-topics, --query, 'Topics[].TopicArn', --output, text
AwsLocal sqs, list-queues, --query, 'QueueUrls', --output, text
AwsLocal lambda, list-functions, --query, 'Functions[].[FunctionName,Runtime,Handler]', --output, text
AwsLocal s3, ls
AwsLocal dynamodb, list-tables, --query, 'TableNames', --output, text
AwsLocal apigateway, get-rest-apis, --query, 'items[].[id,name]', --output, text
