import { DynamoDBClient } from '@aws-sdk/client-dynamodb';
import { DynamoDBDocumentClient, GetCommand } from '@aws-sdk/lib-dynamodb';
import { S3Client, GetObjectCommand } from '@aws-sdk/client-s3';

// Lambda exposta pelo API Gateway: GET /comprovantes/{txId}.
// O DynamoDB e o indice (existe ou nao?); o S3 guarda o comprovante completo.
const BUCKET = process.env.BUCKET || 'iceibank-comprovantes';
const TABELA = process.env.TABELA || 'comprovantes';
const ENDPOINT = process.env.AWS_ENDPOINT_URL;

const s3 = new S3Client({ forcePathStyle: Boolean(ENDPOINT) });
const dynamo = DynamoDBDocumentClient.from(new DynamoDBClient({}));

// txId e um UUID gerado pelo coordenador. Validar evita que "../outra-coisa" vire chave do S3.
const FORMATO_TXID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

function resposta(status, corpo) {
  return {
    statusCode: status,
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(corpo),
  };
}

async function lerDoS3(txId) {
  try {
    const objeto = await s3.send(new GetObjectCommand({ Bucket: BUCKET, Key: `comprovantes/${txId}.json` }));
    return JSON.parse(await objeto.Body.transformToString());
  } catch (erro) {
    if (erro.name === 'NoSuchKey') return null;
    throw erro;
  }
}

export async function handler(event) {
  const txId = event.pathParameters?.txId;
  if (!txId || !FORMATO_TXID.test(txId)) {
    return resposta(400, { erro: 'Informe um txId valido (UUID).' });
  }
  try {
    const { Item: indice } = await dynamo.send(new GetCommand({ TableName: TABELA, Key: { txId } }));
    if (!indice) {
      return resposta(404, { erro: 'Comprovante nao encontrado.', txId });
    }
    // Indice existe mas o objeto sumiu do S3: devolve o que o indice sabe, avisando.
    const comprovante = (await lerDoS3(txId)) ?? { ...indice, aviso: 'comprovante completo indisponivel no S3' };
    return resposta(200, comprovante);
  } catch (erro) {
    console.error('falha ao consultar comprovante', txId, erro);
    return resposta(500, { erro: 'Falha ao consultar o comprovante.' });
  }
}
