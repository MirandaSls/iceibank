package br.pucminas.icei.iceibank.agencia.doispc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.pucminas.icei.iceibank.agencia.model.Conta;
import br.pucminas.icei.iceibank.agencia.model.EstadoAgencia;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Tres agencias em memoria; a Agencia 2 e a coordenadora (lider). */
class CoordenadorTest {

    @TempDir
    Path pasta;

    private final EstadoAgencia[] estados = new EstadoAgencia[3];
    private final List<Coordenacao> publicadas = new ArrayList<>();
    private RedeFalsa rede;
    private Coordenador coordenador;

    @BeforeEach
    void subirAgencias() {
        rede = new RedeFalsa();
        for (int id = 0; id < 3; id++) {
            estados[id] = new EstadoAgencia(id, pasta.resolve("ag" + id).toString());
            rede.registrar(id, new Participante(estados[id], rede, Falhas.desligadas(pasta, id)));
        }
        estados[0].contas().put(0, new Conta(0, "Ana", new BigDecimal("1000")));
        estados[0].contas().put(3, new Conta(3, "Carla", new BigDecimal("0")));
        estados[1].contas().put(1, new Conta(1, "Bruno", new BigDecimal("500")));
        coordenador = novoCoordenador(Falhas.desligadas(pasta, 2));
    }

    private Coordenador novoCoordenador(Falhas falhas) {
        Coordenador c = new Coordenador(estados[2], rede, falhas, publicadas::add);
        rede.registrarCoordenador(2, c);
        return c;
    }

    private BigDecimal saldo(int agencia, int conta) {
        return estados[agencia].contas().get(conta).getSaldo();
    }

    private BigDecimal reservado(int agencia, int conta) {
        return estados[agencia].contas().get(conta).getReservado();
    }

    private BigDecimal somaDosSaldos() {
        BigDecimal soma = BigDecimal.ZERO;
        for (EstadoAgencia e : estados) {
            for (Conta c : e.contas().values()) {
                soma = soma.add(c.getSaldo());
            }
        }
        return soma;
    }

    @Test
    @DisplayName("todos votam SIM: COMMIT, debito e credito aplicados e transacao concluida")
    void commitEntreAgencias() {
        ResultadoCoordenacao r = coordenador.coordenar(0, 1, new BigDecimal("100"));

        assertEquals("COMMIT", r.resultado());
        assertEquals(0, new BigDecimal("900").compareTo(saldo(0, 0)));
        assertEquals(0, new BigDecimal("600").compareTo(saldo(1, 1)));
        assertEquals(0, BigDecimal.ZERO.compareTo(reservado(0, 0)));
        assertEquals(Coordenacao.CONCLUIDA, estados[2].coordenacoes().get(r.txId()).estado);
        assertEquals(1, publicadas.size(), "o resultado vai para a nuvem (melhor esforco)");
    }

    @Test
    @DisplayName("saldo insuficiente: ABORT com o motivo e nenhum efeito residual")
    void abortSemSaldo() {
        BigDecimal somaAntes = somaDosSaldos();

        ResultadoCoordenacao r = coordenador.coordenar(0, 1, new BigDecimal("5000"));

        assertEquals("ABORT", r.resultado());
        assertTrue(r.motivos().contains("Saldo insuficiente."));
        assertEquals(somaAntes, somaDosSaldos());
        assertEquals(0, BigDecimal.ZERO.compareTo(reservado(0, 0)));
    }

    @Test
    @DisplayName("conta de destino inexistente: ABORT e o debito NAO acontece (no Sprint 2 o dinheiro sumia)")
    void abortDestinoInexistente() {
        ResultadoCoordenacao r = coordenador.coordenar(0, 99, new BigDecimal("100"));

        assertEquals("ABORT", r.resultado());
        assertEquals(0, new BigDecimal("1000").compareTo(saldo(0, 0)));
        assertEquals(0, BigDecimal.ZERO.compareTo(reservado(0, 0)));
    }

    @Test
    @DisplayName("transferencia dentro da mesma agencia tambem passa pelo 2PC")
    void mesmaAgencia() {
        ResultadoCoordenacao r = coordenador.coordenar(0, 3, new BigDecimal("40"));

        assertEquals("COMMIT", r.resultado());
        assertEquals(0, new BigDecimal("960").compareTo(saldo(0, 0)));
        assertEquals(0, new BigDecimal("40").compareTo(saldo(0, 3)));
    }

    @Test
    @DisplayName("participante fora do ar na fase 1 conta como NAO: ABORT, reserva liberada")
    void participanteForaNaFase1() {
        rede.derrubar(1);

        ResultadoCoordenacao r = coordenador.coordenar(0, 1, new BigDecimal("100"));

        assertEquals("ABORT", r.resultado());
        assertEquals(0, new BigDecimal("1000").compareTo(saldo(0, 0)));
        assertEquals(0, BigDecimal.ZERO.compareTo(reservado(0, 0)));
        assertTrue(r.pendentesDeConfirmacao().contains(1), "o ABORT da Agencia 1 fica para a reentrega");

        rede.religar(1);
        coordenador.reentregarPendentes();
        assertEquals(Coordenacao.CONCLUIDA, estados[2].coordenacoes().get(r.txId()).estado);
    }

    @Test
    @DisplayName("COMMIT gravado e coordenador cai antes de entregar: ao voltar, a reentrega completa a transferencia")
    void coordenadorCaiAposDecidir() {
        Coordenador comFalha = novoCoordenador(Falhas.simuladas(pasta, 2, Falhas.COORDENADOR_APOS_DECIDIR));
        assertThrows(Falhas.QuedaSimulada.class, () -> comFalha.coordenar(0, 1, new BigDecimal("100")));
        assertEquals(0, new BigDecimal("100").compareTo(reservado(0, 0)), "participante em duvida");

        // reinicio: estado relido do disco
        estados[2] = new EstadoAgencia(2, pasta.resolve("ag2").toString());
        Coordenador reiniciado = novoCoordenador(Falhas.desligadas(pasta, 2));
        reiniciado.recuperar();
        reiniciado.reentregarPendentes();

        assertEquals(0, new BigDecimal("900").compareTo(saldo(0, 0)));
        assertEquals(0, new BigDecimal("600").compareTo(saldo(1, 1)));
        assertEquals(0, BigDecimal.ZERO.compareTo(reservado(0, 0)));
    }

    @Test
    @DisplayName("coordenador cai antes de decidir: ao voltar presume ABORT e os participantes liberam a reserva")
    void abortoPresumido() {
        Coordenador comFalha = novoCoordenador(Falhas.simuladas(pasta, 2, Falhas.COORDENADOR_ANTES_DE_DECIDIR));
        assertThrows(Falhas.QuedaSimulada.class, () -> comFalha.coordenar(0, 1, new BigDecimal("100")));

        estados[2] = new EstadoAgencia(2, pasta.resolve("ag2").toString());
        Coordenacao pendente = estados[2].coordenacoes().values().iterator().next();
        assertEquals(Coordenacao.PREPARANDO, pendente.estado);

        Coordenador reiniciado = novoCoordenador(Falhas.desligadas(pasta, 2));
        reiniciado.recuperar();
        assertEquals("ABORT", reiniciado.statusDe(pendente.txId).decisao());

        reiniciado.reentregarPendentes();
        assertEquals(0, new BigDecimal("1000").compareTo(saldo(0, 0)));
        assertEquals(0, BigDecimal.ZERO.compareTo(reservado(0, 0)));
    }

    @Test
    @DisplayName("transacao desconhecida pelo coordenador responde ABORT (aborto presumido)")
    void statusDesconhecida() {
        assertEquals("ABORT", coordenador.statusDe("nao-existe").decisao());
    }
}
