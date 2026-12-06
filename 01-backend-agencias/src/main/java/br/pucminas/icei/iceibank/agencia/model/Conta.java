package br.pucminas.icei.iceibank.agencia.model;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;

/**
 * Conta bancaria mantida pela agencia dona dela.
 *
 * <p>Sprint 4: a conta passa a ter um valor {@code reservado}, travado por transferencias 2PC que
 * votaram SIM e ainda nao receberam a decisao. So o {@code disponivel} (saldo - reservado) pode
 * ser gasto; o estado inteiro e gravado em disco pela {@link EstadoAgencia}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class Conta {

    private final int id;
    private final String nomeAluno;
    private BigDecimal saldo;
    private BigDecimal reservado;

    /** Cria a conta com id, nome do titular e saldo inicial (zero se vier nulo), sem reservas. */
    public Conta(int id, String nomeAluno, BigDecimal saldoInicial) {
        this(id, nomeAluno, saldoInicial, BigDecimal.ZERO);
    }

    /** Usado ao reler a conta do disco: restaura tambem o valor reservado. */
    @JsonCreator
    public Conta(@JsonProperty("id") int id,
            @JsonProperty("nomeAluno") String nomeAluno,
            @JsonProperty("saldo") BigDecimal saldo,
            @JsonProperty("reservado") BigDecimal reservado) {
        this.id = id;
        this.nomeAluno = nomeAluno;
        this.saldo = saldo == null ? BigDecimal.ZERO : saldo;
        this.reservado = reservado == null ? BigDecimal.ZERO : reservado;
    }

    /** Devolve o numero da conta. */
    public int getId() {
        return id;
    }

    /** Devolve o nome do titular da conta. */
    public String getNomeAluno() {
        return nomeAluno;
    }

    /** Devolve o saldo atual (inclui o que esta reservado). */
    public synchronized BigDecimal getSaldo() {
        return saldo;
    }

    /** Valor travado por transferencias 2PC ainda sem decisao. */
    public synchronized BigDecimal getReservado() {
        return reservado;
    }

    /** O que realmente pode ser gasto agora: saldo menos reservado. */
    public synchronized BigDecimal getDisponivel() {
        return saldo.subtract(reservado);
    }

    /**
     * Soma o valor ao saldo. synchronized para que duas requisicoes simultaneas nao percam uma
     * atualizacao.
     */
    public synchronized void creditar(BigDecimal valor) {
        saldo = saldo.add(valor);
    }

    /**
     * Subtrai o valor do saldo. Nao valida se ha saldo: quem chama deve conferir antes com
     * temSaldoPara.
     */
    public synchronized void debitar(BigDecimal valor) {
        saldo = saldo.subtract(valor);
    }

    /** Diz se o saldo DISPONIVEL (fora as reservas) cobre o valor pedido. */
    public synchronized boolean temSaldoPara(BigDecimal valor) {
        return getDisponivel().compareTo(valor) >= 0;
    }

    /** Fase 1 do 2PC: trava o valor sem debitar. */
    public synchronized void reservar(BigDecimal valor) {
        reservado = reservado.add(valor);
    }

    /** ABORT: devolve o valor travado ao disponivel. */
    public synchronized void liberarReserva(BigDecimal valor) {
        reservado = reservado.subtract(valor);
    }

    /** COMMIT de um debito: o valor travado sai de fato do saldo. */
    public synchronized void efetivarDebitoReservado(BigDecimal valor) {
        reservado = reservado.subtract(valor);
        saldo = saldo.subtract(valor);
    }
}
