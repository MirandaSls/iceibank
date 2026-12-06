# Print 3 (token-interno-401.png): rota interna recusa chamada sem o token compartilhado.
. "$PSScriptRoot\comum.ps1"
Get-Date
Titulo 'GET /2pc/transacoes SEM x-token-interno'
Chamar 'GET' "$(Url 0)/2pc/transacoes"
Titulo 'POST /bully/coordenador com token ERRADO (tentativa de se anunciar lider)'
Chamar 'POST' "$(Url 0)/bully/coordenador" @{ 'x-token-interno' = 'chute' } '{"liderId":2,"vetorEnvio":[0,0,1]}'
Titulo 'GET /2pc/transacoes COM o token'
(Chamar 'GET' "$(Url 0)/2pc/transacoes" $h).Substring(0, 9) + ' (ok)'
Titulo 'GET /bully/lider continua publico (o app Flutter usa)'
Chamar 'GET' "$(Url 0)/bully/lider"
