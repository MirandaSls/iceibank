package br.pucminas.icei.iceibank.agencia.doispc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.pucminas.icei.iceibank.agencia.model.Conta;
import br.pucminas.icei.iceibank.agencia.model.EstadoAgencia;
import java.math.BigDecimal;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ParticipanteTest {

    @TempDir
    Path pasta;

    private EstadoAgencia estado;
    private RedeFalsa rede;
    private Participante participante;

    @BeforeEach
    void preparar() {
        estado = new EstadoAgencia(0, pasta.toString());
        estado.contas().put(0, new Conta(0, "Ana", new BigDecimal("1000")));
        estado.contas().put(3, new Conta(3, "Carla", new BigDecimal("50")));
        rede = new RedeFalsa();
        participante = new Participante(estado, rede, Falhas.desligadas(pasta, 0));
        rede.registrar(0, participante);
    }

    private static PedidoPreparar debito(String txId, int conta, String valor) {
        return new PedidoPreparar(txId, new Operacao(Operacao.DEBITO, conta, new BigDecimal(valor)), 2, null);
    }

    private static PedidoPreparar credito(String txId, int conta, String valor) {
        return new PedidoPreparar(txId, new Operacao(Operacao.CREDITO, conta, new BigDecimal(valor)), 2, null);
    }

    private BigDecimal saldo(int conta) {
        return estado.contas().get(conta).getSaldo();
    }

    private BigDecimal reservado(int conta) {
        return estado.contas().get(conta).getReservado();
    }

    @Test
    @DisplayName("SIM no debito reserva o valor e a promessa ja esta no disco quando a resposta sai")
    void simReservaEGravaAntesDeResponder() {
        RespostaVoto voto = participante.preparar(debito("tx-1", 0, "100"));

        assertEquals("SIM", voto.voto());
        assertEquals(0, new BigDecimal("100").compareTo(reservado(0)));
        assertEquals(0, new BigDecimal("1000").compareTo(saldo(0)), "fase 1 nao debita, so reserva");

        EstadoAgencia relido = new EstadoAgencia(0, pasta.toString());
        assertEquals(Participacao.PREPARADO, relido.participacoes().get("tx-1:DEBITO").estado());
        assertEquals(0, new BigDecimal("100").compareTo(relido.contas().get(0).getReservado()));
    }

    @Test
    @DisplayName("saldo disponivel insuficiente vota NAO, com motivo, e nao reserva nada")
    void naoSemSaldo() {
        RespostaVoto voto = participante.preparar(debito("tx-1", 3, "51"));

        assertEquals("NAO", voto.voto());
        assertEquals("Saldo insuficiente.", voto.motivo());
        assertEquals(0, BigDecimal.ZERO.compareTo(reservado(3)));
    }

    @Test
    @DisplayName("conta que nao existe nesta agencia vota NAO")
    void naoContaInexistente() {
        RespostaVoto voto = participante.preparar(credito("tx-1", 99, "10"));
        assertEquals("NAO", voto.voto());
        assertNotNull(voto.motivo());
    }

    @Test
    @DisplayName("o valor reservado nao pode ser gasto por outra transferencia simultanea")
    void reservaImpedeGastoDuplo() {
        assertEquals("SIM", participante.preparar(debito("tx-1", 0, "800")).voto());
        assertEquals("NAO", participante.preparar(debito("tx-2", 0, "300")).voto());
    }

    @Test
    @DisplayName("preparar repetido (reenvio do coordenador) responde o mesmo voto sem reservar de novo")
    void prepararIdempotente() {
        participante.preparar(debito("tx-1", 0, "100"));
        RespostaVoto repetido = participante.preparar(debito("tx-1", 0, "100"));

        assertEquals("SIM", repetido.voto());
        assertEquals(0, new BigDecimal("100").compareTo(reservado(0)));
    }

    @Test
    @DisplayName("COMMIT aplicado duas vezes debita uma vez so e libera a reserva")
    void commitIdempotente() {
        participante.preparar(debito("tx-1", 0, "100"));

        assertTrue(participante.decidir(new PedidoDecisao("tx-1", "COMMIT", null)).ok());
        assertTrue(participante.decidir(new PedidoDecisao("tx-1", "COMMIT", null)).ok());

        assertEquals(0, new BigDecimal("900").compareTo(saldo(0)));
        assertEquals(0, BigDecimal.ZERO.compareTo(reservado(0)));
        assertEquals(Participacao.COMMITADO, estado.participacoes().get("tx-1:DEBITO").estado());
    }

    @Test
    @DisplayName("decisao contraria a uma ja aplicada (COMMIT depois de ABORT) e recusada, sem mexer no saldo")
    void decisaoConflitanteRecusada() {
        participante.preparar(debito("tx-1", 0, "100"));
        participante.decidir(new PedidoDecisao("tx-1", "ABORT", null));

        RespostaDecisao commit = participante.decidir(new PedidoDecisao("tx-1", "COMMIT", null));

        assertFalse(commit.ok());
        assertNotNull(commit.erro());
        assertEquals(0, new BigDecimal("1000").compareTo(saldo(0)));
    }

    @Test
    @DisplayName("ABORT libera a reserva e o saldo fica igual")
    void abortLiberaReserva() {
        participante.preparar(debito("tx-2", 0, "100"));

        participante.decidir(new PedidoDecisao("tx-2", "ABORT", null));

        assertEquals(0, new BigDecimal("1000").compareTo(saldo(0)));
        assertEquals(0, BigDecimal.ZERO.compareTo(reservado(0)));
    }

    @Test
    @DisplayName("mesma agencia participa duas vezes (debito e credito) e o COMMIT aplica as duas")
    void debitoECreditoNaMesmaAgencia() {
        participante.preparar(debito("tx-1", 0, "100"));
        participante.preparar(credito("tx-1", 3, "100"));

        participante.decidir(new PedidoDecisao("tx-1", "COMMIT", null));

        assertEquals(0, new BigDecimal("900").compareTo(saldo(0)));
        assertEquals(0, new BigDecimal("150").compareTo(saldo(3)));
    }

    @Test
    @DisplayName("ABORT de transacao desconhecida e aceito; COMMIT de desconhecida e recusado")
    void decisaoDeTransacaoDesconhecida() {
        assertTrue(participante.decidir(new PedidoDecisao("nunca-vi", "ABORT", null)).ok());
        RespostaDecisao commit = participante.decidir(new PedidoDecisao("nunca-vi", "COMMIT", null));
        assertFalse(commit.ok());
        assertNotNull(commit.erro());
    }

    @Test
    @DisplayName("em duvida, o participante pergunta ao coordenador e aplica a decisao que receber")
    void resolveDuvidaConsultandoCoordenador() {
        participante.preparar(debito("tx-9", 0, "100"));
        EstadoAgencia estadoCoord = new EstadoAgencia(2, pasta.resolve("coord").toString());
        rede.registrarCoordenador(2, new Coordenador(estadoCoord, rede, Falhas.desligadas(pasta, 2), c -> { }));

        participante.resolverEmDuvida();

        // o coordenador nao conhece tx-9 -> aborto presumido
        assertEquals(Participacao.ABORTADO, estado.participacoes().get("tx-9:DEBITO").estado());
        assertEquals(0, BigDecimal.ZERO.compareTo(reservado(0)));
    }

    @Test
    @DisplayName("com o coordenador fora, a reserva continua presa (bloqueio do 2PC)")
    void bloqueiaSemCoordenador() {
        participante.preparar(debito("tx-9", 0, "100"));
        rede.derrubar(2);

        participante.resolverEmDuvida();

        assertEquals(Participacao.PREPARADO, estado.participacoes().get("tx-9:DEBITO").estado());
        assertEquals(0, new BigDecimal("100").compareTo(reservado(0)));
    }

    @Test
    @DisplayName("falha injetada depois de votar: a promessa ja esta no disco quando o processo cai")
    void falhaAposVotarDeixaPromessaNoDisco() {
        Participante comFalha = new Participante(estado, rede,
                Falhas.simuladas(pasta, 0, Falhas.PARTICIPANTE_APOS_VOTAR));

        assertThrows(Falhas.QuedaSimulada.class, () -> comFalha.preparar(debito("tx-1", 0, "100")));

        EstadoAgencia relido = new EstadoAgencia(0, pasta.toString());
        assertEquals(Participacao.PREPARADO, relido.participacoes().get("tx-1:DEBITO").estado());
    }
}
