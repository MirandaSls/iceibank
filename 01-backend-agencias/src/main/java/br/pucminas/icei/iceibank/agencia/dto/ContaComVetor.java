package br.pucminas.icei.iceibank.agencia.dto;

import br.pucminas.icei.iceibank.agencia.model.Conta;
import java.math.BigDecimal;

/**
 * Conta mais o vetor da agencia, que o app guarda para sincronizar depois (offline-first).
 * Sprint 4: tambem mostra o valor reservado pelo 2PC e o disponivel (saldo - reservado).
 */
public record ContaComVetor(int id, String nomeAluno, BigDecimal saldo, BigDecimal reservado,
        BigDecimal disponivel, int[] vetorAtual) {

    /** Monta a resposta juntando os dados da conta com o vetor de relogio informado. */
    public static ContaComVetor de(Conta conta, int[] vetorAtual) {
        return new ContaComVetor(conta.getId(), conta.getNomeAluno(), conta.getSaldo(), conta.getReservado(),
                conta.getDisponivel(), vetorAtual);
    }
}
