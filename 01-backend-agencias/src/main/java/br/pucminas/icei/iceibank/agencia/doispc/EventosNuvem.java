package br.pucminas.icei.iceibank.agencia.doispc;

/**
 * Saida para a nuvem (Parte F): publica o resultado de cada transferencia decidida. Implementacoes
 * NUNCA podem bloquear nem lancar excecao para o coordenador - a nuvem fica fora do caminho critico.
 */
@FunctionalInterface
public interface EventosNuvem {

    /** Publica (melhor esforco) a decisao ja gravada da transacao. */
    void publicarDecisao(Coordenacao coord);
}
