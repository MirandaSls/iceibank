# Print da funcionalidade adicional (saude.png): GET /saude e o healthcheck do compose usando-o.
. "$PSScriptRoot\comum.ps1"
Esperar-Saude
Get-Date
Titulo 'GET /saude (publico, sem JWT nem token interno)'
foreach ($ag in 0, 1, 2) { Chamar 'GET' "$(Url $ag)/saude" }
Titulo 'docker compose ps (STATUS "healthy" vem do healthcheck que chama /saude)'
Compose ps, --format, 'table {{.Service}}\t{{.Status}}'
Titulo 'Healthcheck configurado no container agencia-2'
Compose ps, -q, agencia-2 | ForEach-Object { docker inspect -f '{{json .Config.Healthcheck.Test}}  ultimo: {{(index .State.Health.Log 0).Output}}' $_ }
Titulo 'agencia-1 parada: /saude nao responde e o compose mostra o estado'
Compose stop, agencia-1 | Out-Null
Chamar 'GET' "$(Url 1)/saude" @{} $null 3
Compose ps, -a, --format, 'table {{.Service}}\t{{.Status}}'
Compose start, agencia-1 | Out-Null
