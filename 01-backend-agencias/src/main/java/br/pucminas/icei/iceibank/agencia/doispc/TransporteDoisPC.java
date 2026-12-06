package br.pucminas.icei.iceibank.agencia.doispc;

import java.util.Map;

/**
 * Chamadas que o 2PC faz as rotas internas das outras agencias. Qualquer falha de rede ou
 * timeout vira {@link AgenciaInacessivelException}: para o coordenador isso e um voto NAO.
 */
public interface TransporteDoisPC {

    /** Fase 1: pede o voto (POST /2pc/preparar). */
    RespostaVoto preparar(int agencia, PedidoPreparar pedido);

    /** Fase 2: entrega a decisao (POST /2pc/decidir). */
    RespostaDecisao decidir(int agencia, PedidoDecisao pedido);

    /** Participante em duvida pergunta ao coordenador (GET /2pc/status/{txId}). */
    RespostaStatus status(int agencia, String txId);

    /** Agencia que nao e a lider repassa a transferencia para a lider (POST /2pc/coordenar). */
    RespostaEncaminhada encaminharCoordenacao(int agencia, Map<String, Object> corpo);

    /** Status HTTP e corpo devolvidos pela lider, repassados tal e qual ao cliente. */
    record RespostaEncaminhada(int status, Object corpo) {
    }
}
