# Funcoes compartilhadas pelos roteiros de demonstracao do Sprint 4 (prints de 05-evidencias/sprint4).
# Uso: . "$PSScriptRoot\comum.ps1"   (le TOKEN_INTERNO do .env e faz login para obter um JWT)
$ErrorActionPreference = 'Stop'
$raiz = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
Set-Location $raiz

$segredos = @{}
Get-Content (Join-Path $raiz '.env') | Where-Object { $_ -match '^\s*[A-Z_]+=' } | ForEach-Object {
    $nome, $valor = $_ -split '=', 2
    $segredos[$nome.Trim()] = $valor.Trim()
}
$TOKEN_INTERNO = $segredos['TOKEN_INTERNO']
$env:TOKEN_INTERNO = $TOKEN_INTERNO
$h = @{ 'x-token-interno' = $TOKEN_INTERNO }

function Url([int]$agencia) { "http://localhost:$(4000 + $agencia)" }

function Entrar {
    $corpo = '{"usuario":"ana","senha":"senha123"}'
    $script:jwt = (Invoke-RestMethod -Uri "$(Url 0)/auth/login" -Method Post -ContentType 'application/json' -Body $corpo).token
    $script:a = @{ Authorization = "Bearer $script:jwt" }
}

# Mostra o resultado de uma chamada HTTP em uma linha, inclusive quando o status e de erro.
function Chamar([string]$metodo, [string]$url, $cabecalhos = @{}, [string]$corpo = $null, [int]$prazo = 20) {
    try {
        $p = @{ Uri = $url; Method = $metodo; Headers = $cabecalhos; TimeoutSec = $prazo; UseBasicParsing = $true }
        if ($corpo) { $p.ContentType = 'application/json'; $p.Body = $corpo }
        $r = Invoke-WebRequest @p
        "HTTP $($r.StatusCode) $($r.Content)"
    } catch {
        $resp = $_.Exception.Response
        if (-not $resp) { return "SEM RESPOSTA: $($_.Exception.Message)" }
        $corpo = $_.ErrorDetails.Message
        if (-not $corpo) {
            # PowerShell 5.1 nem sempre preenche ErrorDetails: le o corpo direto da resposta.
            $leitor = New-Object System.IO.StreamReader($resp.GetResponseStream())
            $corpo = $leitor.ReadToEnd()
        }
        "HTTP $([int]$resp.StatusCode) $corpo"
    }
}

function Transferir([int]$origem, [int]$destino, [decimal]$valor, [int]$porAgencia = 0) {
    Chamar 'POST' "$(Url $porAgencia)/transferencias" $script:a "{`"idOrigem`":$origem,`"idDestino`":$destino,`"valor`":$valor}"
}

function Conta([int]$id) {
    $ag = $id % 3
    try {
        $c = Invoke-RestMethod -Uri "$(Url $ag)/contas/$id" -Headers $script:a -TimeoutSec 3
        "conta {0} (Ag{1}): saldo={2} reservado={3} disponivel={4}" -f $c.id, $ag, $c.saldo, $c.reservado, $c.disponivel
    } catch { "conta $id (Ag$ag): agencia fora do ar" }
}

# Soma dos saldos das contas 0, 1 e 2: o invariante da Parte D.
function Soma {
    $total = 0
    foreach ($id in 0, 1, 2) {
        try { $total += (Invoke-RestMethod -Uri "$(Url ($id % 3))/contas/$id" -Headers $script:a -TimeoutSec 3).saldo }
        catch { return 'indisponivel (agencia fora do ar)' }
    }
    $total
}

function Titulo([string]$texto) { Write-Host "`n>>> $texto" -ForegroundColor Cyan }

function Esperar-Saude([int[]]$agencias = @(0, 1, 2), [int]$segundos = 90) {
    $limite = (Get-Date).AddSeconds($segundos)
    foreach ($ag in $agencias) {
        while ((Get-Date) -lt $limite) {
            try { Invoke-RestMethod -Uri "$(Url $ag)/saude" -TimeoutSec 2 | Out-Null; break } catch { Start-Sleep 1 }
        }
    }
}

function Logs([string]$servico, [string]$filtro = '2PC_', [string]$desde = '2m') {
    docker compose logs $servico --since $desde --no-log-prefix 2>$null | Select-String $filtro |
        ForEach-Object { $_.Line }
}

Entrar

# ---- Parte D: injecao de falhas -------------------------------------------------------------
# Nas funcoes que chamam docker, $ErrorActionPreference volta a 'Continue' (escopo da funcao):
# no PowerShell 5.1 o progresso que o docker escreve no stderr viraria excecao com 'Stop'.

function Lider-Vista([int]$agencia) {
    try { (Invoke-RestMethod -Uri "$(Url $agencia)/bully/lider" -TimeoutSec 2).liderAtual } catch { 'fora do ar' }
}

function Esperar-Lider([int]$lider = 2, [int]$segundos = 90) {
    $limite = (Get-Date).AddSeconds($segundos)
    while ((Get-Date) -lt $limite) {
        $vistos = 0..2 | ForEach-Object { Lider-Vista $_ }
        if (@($vistos | Where-Object { "$_" -eq "$lider" }).Count -eq 3) { return }
        Start-Sleep 1
    }
    Write-Host "AVISO: as agencias nao convergiram para a lider $lider" -ForegroundColor Yellow
}

# Liga FALHA_2PC numa agencia: apaga o marcador antigo e recria o container com a variavel.
function Ativar-Falha([int]$agencia, [string]$ponto) {
    $ErrorActionPreference = 'Continue'
    docker compose exec -T "agencia-$agencia" sh -c 'rm -f /dados/falha-*' 2>&1 | Out-Null
    Set-Item -Path "Env:FALHA_2PC_$agencia" -Value $ponto
    docker compose up -d "agencia-$agencia" 2>&1 | Out-Null
    Esperar-Saude
    Esperar-Lider 2
    "FALHA_2PC_$agencia=$ponto (container agencia-$agencia recriado com a falha armada)"
}

function Desativar-Falhas {
    $ErrorActionPreference = 'Continue'
    foreach ($ag in 0, 1, 2) { Remove-Item "Env:FALHA_2PC_$ag" -ErrorAction SilentlyContinue }
    docker compose up -d agencia-0 agencia-1 agencia-2 2>&1 | Out-Null
}

function Compose([string[]]$argumentos) {
    $ErrorActionPreference = 'Continue'
    docker compose @argumentos 2>&1 | ForEach-Object { "$_" } | Where-Object { $_ -match '\S' }
}

function Estado-Docker([string]$servico) {
    $ErrorActionPreference = 'Continue'
    $id = docker compose ps -a -q $servico 2>$null
    docker inspect -f "$servico : {{.State.Status}} (reinicios automaticos: {{.RestartCount}})" $id 2>$null
}

function Linhas-Eventos([int]$agencia, [string]$filtro) {
    $ErrorActionPreference = 'Continue'
    docker compose exec -T "agencia-$agencia" sh -c "grep -h '$filtro' /dados/eventos-agencia-$agencia.jsonl" 2>$null
}

# Espera o evento $tipo da transacao $txId aparecer no log de uma agencia.
function Esperar-Evento([int]$agencia, [string]$tipo, [string]$txId, [int]$segundos = 90) {
    $limite = (Get-Date).AddSeconds($segundos)
    while ((Get-Date) -lt $limite) {
        if (Linhas-Eventos $agencia $txId | Where-Object { $_ -match "`"$tipo`"" }) { return $true }
        Start-Sleep 2
    }
    Write-Host "AVISO: $tipo de $txId nao apareceu na agencia $agencia" -ForegroundColor Yellow
    $false
}

# txId da ultima transacao em que a Agencia 0 votou SIM (o cliente pode ficar sem resposta
# quando a lider cai; a Agencia 0 continua no ar e guarda o voto no log).
function Ultima-Tx {
    $linha = Linhas-Eventos 0 '2PC_VOTO_SIM' | Select-Object -Last 1
    ($linha | ConvertFrom-Json).detalhes.txId
}

function TxId([string]$resposta) {
    if ($resposta -match '"txId":"([0-9a-f-]{36})"') { return $Matches[1] }
    $null
}

# Linha do tempo da transacao, juntando o log (.jsonl) das tres agencias em ordem de hora.
function Eventos-Tx([string]$txId) {
    if (-not $txId) { return "txId nao encontrado" }
    $linhas = foreach ($ag in 0, 1, 2) { Linhas-Eventos $ag $txId }
    $linhas | Where-Object { $_ } | ForEach-Object { $_ | ConvertFrom-Json } | Sort-Object horaParede |
        ForEach-Object {
            $d = ($_.detalhes.PSObject.Properties | Where-Object Name -ne 'txId' |
                ForEach-Object { "$($_.Name)=$($_.Value)" }) -join ' '
            '{0} {1} [{2}] {3} {4}' -f $_.horaParede.Substring(11, 12), $_.agencia,
                ($_.timestampVetorial -join ','), $_.tipo, $d
        }
}

# ---- Parte F: LocalStack ---------------------------------------------------------------------
$API_COMPROVANTES = 'http://localhost:4566/restapis/iceibank/dev/_user_request_/comprovantes'

# awslocal dentro do container (o aviso de deprecacao vai para o stderr e e descartado).
function AwsLocal([string[]]$argumentos) {
    $ErrorActionPreference = 'Continue'
    docker compose exec -T localstack awslocal @argumentos 2>$null
}

# GET simples mostrando status e corpo (curl.exe: o Invoke-WebRequest do PS 5.1 esconde o corpo do 404).
function Http([string]$url) {
    $saida = curl.exe -s -w "`n%{http_code}" $url
    $linhas = $saida -split "`n"
    "HTTP $($linhas[-1]) $(($linhas[0..($linhas.Count - 2)]) -join '')"
}

function Esperar-Comprovante([string]$txId, [int]$segundos = 60) {
    $limite = (Get-Date).AddSeconds($segundos)
    while ((Get-Date) -lt $limite) {
        if ((Http "$API_COMPROVANTES/$txId") -like 'HTTP 200*') { return }
        Start-Sleep 2
    }
    Write-Host "AVISO: comprovante de $txId nao apareceu em $segundos s" -ForegroundColor Yellow
}
