package br.pucminas.icei.iceibank.agencia.doispc;

import br.pucminas.icei.iceibank.agencia.model.EstadoAgencia;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Injecao de falhas (Parte D): derruba o processo num ponto exato do protocolo, UMA unica vez.
 * Um arquivo marcador na pasta de dados impede um loop de quedas a cada reinicio.
 *
 * <p>Ativacao: variavel {@code FALHA_2PC} com um dos pontos abaixo. Para repetir o cenario, apague
 * {@code falha-*.consumida} da pasta de dados.
 */
@Component
public class Falhas {

    public static final String PARTICIPANTE_APOS_VOTAR = "participante-apos-votar";
    public static final String PARTICIPANTE_ANTES_DE_APLICAR = "participante-antes-de-aplicar";
    public static final String COORDENADOR_ANTES_DE_DECIDIR = "coordenador-antes-de-decidir";
    public static final String COORDENADOR_APOS_DECIDIR = "coordenador-apos-decidir";

    private final String pontoAtivo;
    private final Path pastaDados;
    private final int idAgencia;
    private final Runnable derrubar;

    /**
     * Construtor do Spring. A queda usa {@code Runtime.halt}: encerra na hora, sem shutdown hooks
     * nem fechamento gracioso, como uma queda de energia (System.exit esperaria o Spring desligar).
     */
    @Autowired
    public Falhas(@Value("${iceibank.falha-2pc:}") String pontoAtivo,
            @Value("${iceibank.dados.pasta:data}") String pastaDados,
            EstadoAgencia estado) {
        this(pontoAtivo, Paths.get(pastaDados), estado.idAgencia(), () -> Runtime.getRuntime().halt(1));
    }

    Falhas(String pontoAtivo, Path pastaDados, int idAgencia, Runnable derrubar) {
        this.pontoAtivo = pontoAtivo == null ? "" : pontoAtivo.trim();
        this.pastaDados = pastaDados;
        this.idAgencia = idAgencia;
        this.derrubar = derrubar;
    }

    /** Nenhuma falha ativa (usado nos testes e por participantes simulados). */
    public static Falhas desligadas(Path pastaDados, int idAgencia) {
        return new Falhas("", pastaDados, idAgencia, () -> { });
    }

    /** Para testes: em vez de matar a JVM, lanca {@link QuedaSimulada} no ponto pedido. */
    static Falhas simuladas(Path pastaDados, int idAgencia, String ponto) {
        return new Falhas(ponto, pastaDados, idAgencia, () -> {
            throw new QuedaSimulada(ponto);
        });
    }

    /** Se {@code ponto} for o ponto ativo e ainda nao tiver sido usado, derruba a agencia agora. */
    public void falhar(String ponto) {
        if (!pontoAtivo.equals(ponto)) {
            return;
        }
        Path marcador = pastaDados.resolve("falha-" + idAgencia + "-" + ponto + ".consumida");
        if (Files.exists(marcador)) {
            return;
        }
        try {
            Files.createDirectories(pastaDados);
            Files.writeString(marcador, Instant.now().toString());
        } catch (IOException e) {
            throw new UncheckedIOException("Nao consegui gravar o marcador de falha " + marcador, e);
        }
        System.err.println("[FALHA INJETADA] " + ponto + ": derrubando a agencia " + idAgencia + " agora");
        System.err.flush();
        derrubar.run();
    }

    /** Queda simulada usada nos testes automatizados. */
    public static class QuedaSimulada extends RuntimeException {
        /** Cria a excecao indicando em que ponto do protocolo a queda aconteceu. */
        public QuedaSimulada(String ponto) {
            super("queda simulada em " + ponto);
        }
    }
}
