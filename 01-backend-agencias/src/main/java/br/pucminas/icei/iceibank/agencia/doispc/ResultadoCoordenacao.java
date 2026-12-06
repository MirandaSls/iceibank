package br.pucminas.icei.iceibank.agencia.doispc;

import java.util.List;

/** O que o coordenador devolve ao cliente ao fim de uma transferencia. */
public record ResultadoCoordenacao(
        String txId, String resultado, List<String> motivos, List<Integer> pendentesDeConfirmacao) {
}
