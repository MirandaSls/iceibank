package br.pucminas.icei.iceibank.agencia.doispc;

/** Corpo de {@code POST /2pc/decidir} (fase 2). */
public record PedidoDecisao(String txId, String decisao, int[] vetorEnvio) {
}
