package br.pucminas.icei.iceibank.agencia.doispc;

/** Resposta da fase 2: ok, ou erro se o participante nao conhece a transacao que deveria commitar. */
public record RespostaDecisao(boolean ok, String erro, int[] vetorEnvio) {
}
