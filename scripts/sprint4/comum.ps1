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
