package br.pucminas.icei.iceibank.agencia.doispc;

/** A outra agencia nao respondeu (fora do ar, timeout ou resposta invalida). */
public class AgenciaInacessivelException extends RuntimeException {

    /** Cria a excecao com a explicacao e, se houver, a causa original. */
    public AgenciaInacessivelException(String mensagem, Throwable causa) {
        super(mensagem, causa);
    }

    /** Cria a excecao so com a explicacao. */
    public AgenciaInacessivelException(String mensagem) {
        super(mensagem);
    }
}
