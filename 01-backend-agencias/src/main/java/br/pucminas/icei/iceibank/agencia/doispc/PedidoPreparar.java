package br.pucminas.icei.iceibank.agencia.doispc;

/** Corpo de {@code POST /2pc/preparar} (fase 1). */
public record PedidoPreparar(String txId, Operacao operacao, Integer coordenador, int[] vetorEnvio) {
}
