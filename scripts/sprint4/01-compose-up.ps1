# Print 1 (compose-up.png): as 3 agencias no ar em containers, com healthcheck.
. "$PSScriptRoot\comum.ps1"
Get-Date
Titulo 'docker compose ps'
docker compose ps --format 'table {{.Service}}\t{{.Status}}\t{{.Ports}}'
Titulo 'GET /saude de cada agencia (funcionalidade adicional, usado no healthcheck)'
0..2 | ForEach-Object { Chamar 'GET' "$(Url $_)/saude" }
