package br.pucminas.icei.iceibank.agencia.doispc;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.pucminas.icei.iceibank.agencia.model.EstadoAgencia;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SnsEventosNuvemTest {

    @TempDir
    Path pasta;

    private static Coordenacao decidida(String decisao) {
        Coordenacao coord = Coordenacao.nova("tx-42", List.of(
                new VotoParticipante(0, new Operacao(Operacao.DEBITO, 0, new BigDecimal("25.50"))),
                new VotoParticipante(1, new Operacao(Operacao.CREDITO, 4, new BigDecimal("25.50")))));
        coord.decisao = decisao;
        coord.estado = Coordenacao.DECIDIDA;
        return coord;
    }

    private String log(int agencia) throws IOException {
        Path arquivo = pasta.resolve("eventos-agencia-" + agencia + ".jsonl");
        return Files.exists(arquivo) ? Files.readString(arquivo) : "";
    }

    @Test
    @DisplayName("o evento leva txId, resultado, contas de origem e destino, valor e coordenador")
    void montaEventoDoContrato() {
        Map<String, Object> evento = SnsEventosNuvem.montarEvento(
                decidida(Coordenacao.COMMIT), 2, Instant.parse("2026-12-06T12:00:00Z"));

        assertEquals("tx-42", evento.get("txId"));
        assertEquals("COMMIT", evento.get("resultado"));
        assertEquals(0, evento.get("idOrigem"));
        assertEquals(4, evento.get("idDestino"));
        assertEquals(new BigDecimal("25.50"), evento.get("valor"));
        assertEquals(2, evento.get("coordenador"));
        assertEquals("2026-12-06T12:00:00Z", evento.get("decididaEm"));
    }

    @Test
    @DisplayName("sem SNS_TOPIC_ARN nada e publicado nem registrado")
    void semTopicoNaoPublica() throws Exception {
        EstadoAgencia estado = new EstadoAgencia(2, pasta.toString());
        SnsEventosNuvem nuvem = new SnsEventosNuvem(estado, new ObjectMapper(), "", "", "us-east-1", 500);

        nuvem.publicarDecisao(decidida(Coordenacao.COMMIT));
        nuvem.encerrar();

        assertTrue(!log(2).contains("NUVEM_"));
    }

    @Test
    @DisplayName("nuvem fora do ar: a publicacao falha sem lancar e vira NUVEM_PUBLICACAO_FALHOU no log")
    void nuvemForaDoArNaoAtrapalha() throws Exception {
        EstadoAgencia estado = new EstadoAgencia(2, pasta.toString());
        SnsEventosNuvem nuvem = new SnsEventosNuvem(estado, new ObjectMapper(),
                "arn:aws:sns:us-east-1:000000000000:iceibank-transferencias", "http://127.0.0.1:1",
                "us-east-1", 500);

        assertDoesNotThrow(() -> nuvem.publicarDecisao(decidida(Coordenacao.ABORT)));

        long limite = System.currentTimeMillis() + 10_000;
        while (!log(2).contains("NUVEM_PUBLICACAO_FALHOU") && System.currentTimeMillis() < limite) {
            Thread.sleep(100);
        }
        nuvem.encerrar();
        assertTrue(log(2).contains("NUVEM_PUBLICACAO_FALHOU"));
    }
}
