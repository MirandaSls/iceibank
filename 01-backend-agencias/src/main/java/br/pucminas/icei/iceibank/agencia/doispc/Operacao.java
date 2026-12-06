package br.pucminas.icei.iceibank.agencia.doispc;

import java.math.BigDecimal;

/** O que um participante do 2PC precisa aplicar: debitar ou creditar um valor numa conta. */
public record Operacao(String tipo, int idConta, BigDecimal valor) {

    public static final String DEBITO = "DEBITO";
    public static final String CREDITO = "CREDITO";
}
