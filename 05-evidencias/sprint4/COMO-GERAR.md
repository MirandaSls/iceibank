# Como gerar os prints do Sprint 4

Todos os prints são a janela de um PowerShell rodando um roteiro de `scripts/sprint4/`. Cada
roteiro começa com `Get-Date`, lê `TOKEN_INTERNO` do `.env`, faz login (`ana`/`senha123`) e usa as
agências pelas portas 4000/4001/4002 publicadas pelo compose.

Pré-requisitos: Docker Desktop aberto, `.env` na raiz (copie de `.env.example`) e as agências no ar:

```powershell
docker compose up --build -d
```

Contas usadas: 0 (Agência 0), 1 (Agência 1) e 2 (Agência 2), criadas uma vez com saldo 1000 cada
(`POST /contas` em cada agência; elas ficam no volume). O invariante verificado nos prints é a soma
das três = 3000.

| Print | Roteiro | O que aparece |
|---|---|---|
| `compose-up.png` | `01-compose-up.ps1` | `docker compose ps` com as 3 agências e o RabbitMQ `healthy`, e o `/saude` de cada uma |
| `persistencia-volume.png` | `02-persistencia-volume.ps1` | depósito, `docker compose restart agencia-0`, saldo igual depois |
| `token-interno-401.png` | `03-token-interno-401.ps1` | `/2pc/transacoes` sem token e `/bully/coordenador` com token errado → 401; com token → 200; `/bully/lider` público |
| `2pc-commit.png` | `04-2pc-commit.ps1` | transferência 0→1, COMMIT, logs das duas fases nas 3 agências |
| `2pc-abort.png` | `05-2pc-abort.ps1` | saldo insuficiente e conta 99: 422, nada aplicado, nenhuma reserva |
| `falha-participante.png` | `06-falha-participante.ps1` | cenários 1 e 2 da Parte D |
| `falha-coordenador.png` | `07-falha-coordenador.ps1` | cenário 3 (aborto presumido) |
| `coordenador-apos-decidir.png` | `07b-coordenador-apos-decidir.ps1` | cenário 4 (503 para o cliente, COMMIT aplicado) |
| `bloqueio.png` | `08-bloqueio.ps1` | cenário 5: reserva presa, saque 422, `transacoes.js` com `PREPARADO`, desbloqueio |
| `transacoes-js.png` | `09-transacoes-js.ps1` | `node transacoes.js` depois de um COMMIT |
| `saude.png` | `10-saude.ps1` | funcionalidade extra: `GET /saude` e o healthcheck do compose |
| `observacao-timeout-espurio.png` | (manual, antes do ajuste HTTP/1.1) | ABORT por timeout espúrio, resolvido sem inconsistência |

Para rodar um roteiro:

```powershell
powershell -ExecutionPolicy Bypass -File scripts\sprint4\06-falha-participante.ps1
```

Os roteiros de falha (06 a 08) recriam o container com `FALHA_2PC_<id>` e, no final, chamam
`Desativar-Falhas`, que recria os containers sem a variável. O `08-bloqueio.ps1` desliga o
reinício automático da `agencia-2` (`docker update --restart=no`) para ela ficar fora; o
`Desativar-Falhas` final recria o container e o `restart: on-failure` volta a valer.

## Parte F (LocalStack)

Precisa de `LOCALSTACK_AUTH_TOKEN` e `SNS_TOPIC_ARN` no `.env`.

```powershell
docker compose --profile nuvem up --build -d
docker compose exec localstack sh /scripts/init.sh
```

O LocalStack roda sem persistência: depois de reiniciá-lo (o roteiro 14 o para), rode o
`init.sh` de novo.

| Print | Roteiro | O que aparece |
|---|---|---|
| `localstack-saude.png` | `11-localstack-saude.ps1` | `/_localstack/health` e os recursos criados pelo `init.sh` |
| `comprovante-s3-dynamo.png` | `12-comprovante-s3-dynamo.ps1` | transferência, `NUVEM_EVENTO_PUBLICADO`, objeto no S3 e item no DynamoDB |
| `api-comprovante.png` | `13-api-comprovante.ps1` | `GET /comprovantes/{txId}`: 200, 404 (inexistente), 400 (inválido) e comprovante de um ABORT |
| `nuvem-fora-do-ar.png` | `14-nuvem-fora-do-ar.ps1` | `docker compose stop localstack`, transferência 200 COMMIT, `NUVEM_PUBLICACAO_FALHOU`, soma 3000 |
