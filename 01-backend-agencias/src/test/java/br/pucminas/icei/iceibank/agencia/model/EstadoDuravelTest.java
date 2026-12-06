package br.pucminas.icei.iceibank.agencia.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.pucminas.icei.iceibank.agencia.doispc.Coordenacao;
import br.pucminas.icei.iceibank.agencia.doispc.Operacao;
import br.pucminas.icei.iceibank.agencia.doispc.Participacao;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EstadoDuravelTest {

    @TempDir
    Path pasta;

    @Test
    @DisplayName("contas, reservas e transacoes sobrevivem a um reinicio (novo objeto lendo o mesmo disco)")
    void sobreviveAReinicio() {
        EstadoAgencia antes = new EstadoAgencia(0, pasta.toString());
        Conta conta = new Conta(0, "Ana", new BigDecimal("1000"));
        conta.reservar(new BigDecimal("100"));
        antes.contas().put(0, conta);
        antes.participacoes().put("tx-1:DEBITO", new Participacao("tx-1", 2,
                new Operacao(Operacao.DEBITO, 0, new BigDecimal("100")), Participacao.PREPARADO, null));
        Coordenacao coord = Coordenacao.nova("tx-2", List.of());
        antes.coordenacoes().put("tx-2", coord);
        antes.mensagensProcessadas().add("msg-1");
        antes.salvar();

        EstadoAgencia depois = new EstadoAgencia(0, pasta.toString());

        Conta lida = depois.contas().get(0);
        assertEquals(0, new BigDecimal("1000").compareTo(lida.getSaldo()));
        assertEquals(0, new BigDecimal("100").compareTo(lida.getReservado()));
        assertEquals(0, new BigDecimal("900").compareTo(lida.getDisponivel()));
        assertEquals(Participacao.PREPARADO, depois.participacoes().get("tx-1:DEBITO").estado());
        assertEquals(Coordenacao.PREPARANDO, depois.coordenacoes().get("tx-2").estado);
        assertTrue(depois.mensagensProcessadas().contains("msg-1"));
    }

    @Test
    @DisplayName("a gravacao usa temporario + rename: no fim so existe o arquivo definitivo")
    void gravacaoAtomicaNaoDeixaTemporario() throws Exception {
        EstadoAgencia estado = new EstadoAgencia(1, pasta.toString());
        estado.contas().put(1, new Conta(1, "Bruno", BigDecimal.TEN));
        estado.salvar();

        assertTrue(Files.exists(pasta.resolve("estado-agencia-1.json")));
        assertFalse(Files.exists(pasta.resolve("estado-agencia-1.json.tmp")));
    }

    @Test
    @DisplayName("sem arquivo no disco a agencia comeca vazia")
    void comecaVazia() {
        EstadoAgencia estado = new EstadoAgencia(2, pasta.toString());
        assertTrue(estado.contas().isEmpty());
        assertTrue(estado.coordenacoes().isEmpty());
        assertTrue(estado.participacoes().isEmpty());
    }
}
