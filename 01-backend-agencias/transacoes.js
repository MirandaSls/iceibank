// Mostra, para cada agencia, as transacoes 2PC que ela conhece e o estado de cada uma (Parte E).
// Script Node sem dependencias (usa o fetch nativo do Node 18+); fala com as rotas internas,
// entao precisa do mesmo TOKEN_INTERNO das agencias.
//
// Uso (PowerShell, na pasta 01-backend-agencias):
//   $env:TOKEN_INTERNO = "troque-este-segredo"; node transacoes.js
// Opcional: $env:PORTA_BASE (padrao 4145) ou $env:AGENCIA_URL_0/1/2 com a URL completa;
// $env:ULTIMAS=N mostra so as N transacoes mais recentes de cada lista (padrao: todas).

const TOKEN = process.env.TOKEN_INTERNO || '';
const PORTA_BASE = parseInt(process.env.PORTA_BASE || '4145', 10);
const ULTIMAS = parseInt(process.env.ULTIMAS || '0', 10);
const AGENCIAS = [0, 1, 2].map((id) => ({
  id,
  url: process.env[`AGENCIA_URL_${id}`] || `http://localhost:${PORTA_BASE + id}`,
}));

if (!TOKEN) {
  console.error('Defina TOKEN_INTERNO (o mesmo segredo das agencias).');
  process.exit(1);
}

async function obter(url, comToken) {
  const resp = await fetch(url, {
    headers: comToken ? { 'x-token-interno': TOKEN } : {},
    signal: AbortSignal.timeout(2000),
  });
  if (!resp.ok) throw new Error(`resposta ${resp.status}${resp.status === 401 ? ' (token interno correto?)' : ''}`);
  return resp.json();
}

function recentes(lista) {
  return ULTIMAS > 0 ? lista.slice(-ULTIMAS) : lista;
}

function curto(txId) {
  return txId.slice(0, 8);
}

for (const agencia of AGENCIAS) {
  console.log(`\n=== Agencia ${agencia.id} (${agencia.url}) ===`);
  try {
    const { liderAtual } = await obter(`${agencia.url}/bully/lider`, false);
    const { coordenacoes, participacoes, vetor } = await obter(`${agencia.url}/2pc/transacoes`, true);
    console.log(`  lider=${liderAtual}  vetor=[${vetor.join(',')}]`);
    for (const c of recentes(coordenacoes)) {
      const votos = c.participantes
        .map((p) => `Ag${p.agencia}:${p.operacao.tipo}=${p.voto ?? '?'}${p.confirmou ? '(ok)' : '(pendente)'}`)
        .join(' ');
      console.log(`  [coordenador]  ${curto(c.txId)} estado=${c.estado} decisao=${c.decisao ?? '-'}  ${votos}`);
    }
    for (const p of recentes(participacoes)) {
      const motivo = p.motivo ? ` motivo="${p.motivo}"` : '';
      console.log(
        `  [participante] ${curto(p.txId)} ${p.operacao.tipo} conta ${p.operacao.idConta} valor ${p.operacao.valor}` +
          ` estado=${p.estado} coordenador=Ag${p.coordenador}${motivo}`
      );
    }
    if (coordenacoes.length + participacoes.length === 0) console.log('  (nenhuma transacao)');
    else if (ULTIMAS > 0) console.log(`  (${coordenacoes.length} coordenacoes e ${participacoes.length} participacoes no total)`);
  } catch (erro) {
    console.log(`  fora do ar (${erro.message})`);
  }
}
