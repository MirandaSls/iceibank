package br.pucminas.icei.iceibank.agencia.doispc;

/**
 * O que um participante lembra de uma transacao: quem coordena, o que prometeu e em que estado
 * esta. Gravado em disco ANTES de responder o voto.
 */
public record Participacao(String txId, int coordenador, Operacao operacao, String estado, String motivo) {

    public static final String PREPARADO = "PREPARADO";
    public static final String COMMITADO = "COMMITADO";
    public static final String ABORTADO = "ABORTADO";

    /**
     * Chave no mapa de participacoes. Inclui o tipo porque, entre contas da MESMA agencia, ela
     * participa duas vezes da mesma transacao (debito e credito).
     */
    public static String chave(String txId, String tipo) {
        return txId + ":" + tipo;
    }

    /** Copia com outro estado (o registro e imutavel; o mapa guarda a versao nova). */
    public Participacao comEstado(String novoEstado) {
        return new Participacao(txId, coordenador, operacao, novoEstado, motivo);
    }
}
