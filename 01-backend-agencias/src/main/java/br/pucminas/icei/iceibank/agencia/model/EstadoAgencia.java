package br.pucminas.icei.iceibank.agencia.model;

import br.pucminas.icei.iceibank.agencia.config.ConfigAgencias;
import br.pucminas.icei.iceibank.agencia.doispc.Coordenacao;
import br.pucminas.icei.iceibank.agencia.doispc.Participacao;
import br.pucminas.icei.iceibank.agencia.service.RegistroEventos;
import br.pucminas.icei.iceibank.agencia.service.RelogioVetorial;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Estado de uma agencia: contas, transacoes 2PC (como coordenadora e como participante), relogio
 * vetorial e log de eventos.
 *
 * <p>Sprint 4: tudo que precisa sobreviver a uma queda vive em UM unico arquivo
 * ({@code estado-agencia-N.json}), gravado de forma atomica por {@link #salvar()}. Um arquivo so
 * porque saldo, reserva e estado da transacao mudam juntos: ou todos chegam ao disco, ou nenhum.
 *
 * <p>Concorrencia: quem altera contas ou transacoes faz isso dentro de {@code synchronized (estado)}
 * e chama {@link #salvar()} antes de sair do bloco ({@code salvar} usa o mesmo lock).
 */
@Component
public class EstadoAgencia {

    private static final String SUFIXO_TEMPORARIO = ".tmp";

    private final ObjectMapper mapper = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private final int idAgencia;
    private final RelogioVetorial relogio;
    private final RegistroEventos registro;
    private final Path arquivo;
    private final Map<Integer, Conta> contas = new ConcurrentHashMap<>();
    private final Map<String, Coordenacao> coordenacoes = new LinkedHashMap<>();
    private final Map<String, Participacao> participacoes = new LinkedHashMap<>();
    private final Map<String, ResultadoTransferencia> chavesDeIdempotencia = new ConcurrentHashMap<>();
    private final Set<String> mensagensProcessadas = ConcurrentHashMap.newKeySet();

    /**
     * Cria o estado na subida: relogio vetorial zerado, log em pasta/eventos-agencia-N.jsonl e,
     * se existir, rele o estado-agencia-N.json gravado antes da ultima queda.
     */
    public EstadoAgencia(
            @Value("${iceibank.agencia.id:0}") int idAgencia,
            @Value("${iceibank.dados.pasta:data}") String pastaDados) {
        this.idAgencia = idAgencia;
        this.relogio = new RelogioVetorial(idAgencia, ConfigAgencias.NUMERO_AGENCIAS);
        this.registro = new RegistroEventos("agencia-" + idAgencia, Paths.get(pastaDados));
        this.arquivo = Paths.get(pastaDados).resolve("estado-agencia-" + idAgencia + ".json");
        carregar();
    }

    /** Le o arquivo de estado, se existir. Sem arquivo, a agencia comeca vazia. */
    private void carregar() {
        if (!Files.exists(arquivo)) {
            return;
        }
        try {
            Arquivo lido = mapper.readValue(arquivo.toFile(), Arquivo.class);
            lido.contas().forEach(conta -> contas.put(conta.getId(), conta));
            lido.coordenacoes().forEach(c -> coordenacoes.put(c.txId, c));
            lido.participacoes().forEach(p -> participacoes.put(Participacao.chave(p.txId(), p.operacao().tipo()), p));
            mensagensProcessadas.addAll(lido.mensagensProcessadas());
        } catch (IOException e) {
            throw new UncheckedIOException("Estado em disco ilegivel: " + arquivo, e);
        }
    }

    /**
     * Grava o estado inteiro de forma atomica: escreve num temporario, forca a ida ao disco
     * (fsync) e so entao renomeia por cima do definitivo. Uma queda no meio deixa no disco ou o
     * arquivo antigo inteiro ou o novo inteiro, nunca um JSON pela metade.
     */
    public synchronized void salvar() {
        Arquivo dados = new Arquivo(
                List.copyOf(contas.values()),
                List.copyOf(coordenacoes.values()),
                List.copyOf(participacoes.values()),
                Set.copyOf(mensagensProcessadas));
        Path temporario = arquivo.resolveSibling(arquivo.getFileName() + SUFIXO_TEMPORARIO);
        try {
            byte[] bytes = mapper.writeValueAsBytes(dados);
            try (FileChannel canal = FileChannel.open(temporario, StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
                ByteBuffer buffer = ByteBuffer.wrap(bytes);
                while (buffer.hasRemaining()) {
                    canal.write(buffer);
                }
                canal.force(true);
            }
            Files.move(temporario, arquivo, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException("Falha ao gravar o estado em " + arquivo, e);
        }
    }

    /** Devolve o id desta agencia (0, 1 ou 2). */
    public int idAgencia() {
        return idAgencia;
    }

    /** Devolve o nome usado no log, ex.: "agencia-0". */
    public String nomeAgencia() {
        return "agencia-" + idAgencia;
    }

    /** Devolve o relogio vetorial desta agencia (nao persistido: volta a zero ao reiniciar). */
    public RelogioVetorial relogio() {
        return relogio;
    }

    /** Devolve o registro de eventos (log .jsonl) desta agencia. */
    public RegistroEventos registro() {
        return registro;
    }

    /** Contas desta agencia (id -> Conta). Persistidas em disco a cada {@link #salvar()}. */
    public Map<Integer, Conta> contas() {
        return contas;
    }

    /** Transacoes que esta agencia coordena (txId -> estado). Acesso sob o lock deste objeto. */
    public Map<String, Coordenacao> coordenacoes() {
        return coordenacoes;
    }

    /** Transacoes em que esta agencia participa (txId:tipo -> promessa). Acesso sob o lock deste objeto. */
    public Map<String, Participacao> participacoes() {
        return participacoes;
    }

    /**
     * Resultados ja produzidos para cada {@code Idempotency-Key} recebida (funcionalidade
     * adicional do Sprint 1). Fica so em memoria.
     */
    public Map<String, ResultadoTransferencia> chavesDeIdempotencia() {
        return chavesDeIdempotencia;
    }

    /**
     * Ids das mensagens de credito do RabbitMQ ja aplicadas (Sprint 2). Persistidos junto com as
     * contas: sem isso, uma reentrega depois de um reinicio creditaria duas vezes.
     */
    public Set<String> mensagensProcessadas() {
        return mensagensProcessadas;
    }

    /**
     * Resposta guardada de uma transferencia ja processada.
     *
     * @param impressaoDigital resumo do corpo original, para detectar reuso indevido da chave
     * @param status codigo HTTP devolvido na primeira tentativa
     * @param corpo corpo devolvido na primeira tentativa
     */
    public record ResultadoTransferencia(String impressaoDigital, int status, Object corpo) {
    }

    /** Formato do arquivo estado-agencia-N.json. */
    record Arquivo(
            List<Conta> contas,
            List<Coordenacao> coordenacoes,
            List<Participacao> participacoes,
            Set<String> mensagensProcessadas) {

        Arquivo {
            contas = contas == null ? List.of() : contas;
            coordenacoes = coordenacoes == null ? List.of() : coordenacoes;
            participacoes = participacoes == null ? List.of() : participacoes;
            mensagensProcessadas = mensagensProcessadas == null ? Set.of() : mensagensProcessadas;
        }
    }
}
