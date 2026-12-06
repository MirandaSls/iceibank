package br.pucminas.icei.iceibank.agencia.doispc;

/** Resposta da fase 1: SIM ou NAO (com motivo). */
public record RespostaVoto(String voto, String motivo, int[] vetorEnvio) {

    public static final String SIM = "SIM";
    public static final String NAO = "NAO";
}
