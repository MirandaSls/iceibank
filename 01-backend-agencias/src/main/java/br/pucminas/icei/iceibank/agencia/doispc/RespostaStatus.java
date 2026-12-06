package br.pucminas.icei.iceibank.agencia.doispc;

/** Resposta de {@code GET /2pc/status/{txId}}: COMMIT, ABORT ou EM_ANDAMENTO. */
public record RespostaStatus(String decisao, String observacao) {

    public static final String EM_ANDAMENTO = "EM_ANDAMENTO";
}
