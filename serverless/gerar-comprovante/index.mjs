import { S3Client, PutObjectCommand } from '@aws-sdk/client-s3';
import { DynamoDBClient } from '@aws-sdk/client-dynamodb';
import { DynamoDBDocumentClient, PutCommand } from '@aws-sdk/lib-dynamodb';

// Lambda acionada pela fila SQS: grava o comprovante no S3 e o indice no DynamoDB.
// SQS entrega "pelo menos uma vez" -> a funcao precisa ser IDEMPOTENTE.
const BUCKET = process.env.BUCKET || 'iceibank-comprovantes';
const TABELA = process.env.TABELA || 'comprovantes';
const ENDPOINT = process.env.AWS_ENDPOINT_URL; // definido no LocalStack; ausente na AWS real

const s3 = new S3Client({ forcePathStyle: Boolean(ENDPOINT) });
const dynamo = DynamoDBDocumentClient.from(new DynamoDBClient({}));

function lerEvento(corpo) {
  const externo = JSON.parse(corpo);
  // Sem "raw message delivery", o SNS embrulha o evento no campo Message.
  return externo.Message ? JSON.parse(externo.Message) : externo;
}

export async function handler(event) {
  const falhas = [];
  for (const registro of event.Records) {
    try {
      const ev = lerEvento(registro.body);
      const comprovante = {
        ...ev,
        emitidoEm: new Date().toISOString(),
        mensagem: ev.resultado === 'COMMIT' ? 'Transferencia concluida.' : 'Transferencia nao realizada.',
      };
      // Idempotente por construcao: a chave e o txId, entao a mesma mensagem reescreve o mesmo objeto.
      await s3.send(
        new PutObjectCommand({
          Bucket: BUCKET,
          Key: `comprovantes/${ev.txId}.json`,
          Body: JSON.stringify(comprovante),
          ContentType: 'application/json',
        })
      );
      try {
        await dynamo.send(
          new PutCommand({
            TableName: TABELA,
            Item: {
              txId: ev.txId,
              resultado: ev.resultado,
              valor: ev.valor,
              idOrigem: ev.idOrigem,
              idDestino: ev.idDestino,
              emitidoEm: comprovante.emitidoEm,
            },
            ConditionExpression: 'attribute_not_exists(txId)', // reentrega da mesma mensagem: ignora
          })
        );
      } catch (erro) {
        if (erro.name !== 'ConditionalCheckFailedException') throw erro;
        console.log('comprovante ja registrado (mensagem repetida)', ev.txId);
      }
    } catch (erro) {
      console.error('falha ao processar', registro.messageId, erro);
      falhas.push({ itemIdentifier: registro.messageId }); // so esta mensagem volta para a fila
    }
  }
  return { batchItemFailures: falhas };
}
