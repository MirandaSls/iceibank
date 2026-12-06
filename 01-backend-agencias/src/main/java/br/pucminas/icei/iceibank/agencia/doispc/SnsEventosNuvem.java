package br.pucminas.icei.iceibank.agencia.doispc;

import static br.pucminas.icei.iceibank.agencia.controller.ContasController.detalhes;

import br.pucminas.icei.iceibank.agencia.model.EstadoAgencia;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.SnsClientBuilder;

/**
 * Publica no SNS o resultado de cada transferencia decidida (Parte F). So fica ativo com
 * {@code SNS_TOPIC_ARN} definido; o endpoint vem de {@code AWS_ENDPOINT_URL} (o LocalStack).
 *
 * <p>Fora do caminho critico: a publicacao roda numa thread propria, com timeout curto, e qualquer
 * erro vira so o evento {@code NUVEM_PUBLICACAO_FALHOU} no log. A transferencia nunca espera a nuvem.
 */
@Component
public class SnsEventosNuvem implements EventosNuvem {

    private final EstadoAgencia estado;
    private final ObjectMapper mapper;
    private final String topico;
    private final SnsClient sns;
    private final ExecutorService fila = Executors.newSingleThreadExecutor(tarefa -> {
        Thread thread = new Thread(tarefa, "nuvem-sns");
        thread.setDaemon(true);
        return thread;
    });

    /** Monta o cliente SNS so se houver topico configurado; sem topico, nada e publicado. */
    public SnsEventosNuvem(EstadoAgencia estado, ObjectMapper mapper,
            @Value("${iceibank.nuvem.sns-topic-arn:}") String topico,
            @Value("${iceibank.nuvem.endpoint:}") String endpoint,
            @Value("${iceibank.nuvem.regiao:us-east-1}") String regiao,
            @Value("${iceibank.nuvem.timeout-ms:2000}") long timeoutMs) {
        this.estado = estado;
        this.mapper = mapper;
        this.topico = topico == null ? "" : topico.trim();
        this.sns = this.topico.isEmpty() ? null : criarCliente(endpoint, regiao, Duration.ofMillis(timeoutMs));
    }

    private static SnsClient criarCliente(String endpoint, String regiao, Duration timeout) {
        SnsClientBuilder builder = SnsClient.builder()
                .region(Region.of(regiao))
                .overrideConfiguration(c -> c.apiCallTimeout(timeout).apiCallAttemptTimeout(timeout));
        if (endpoint != null && !endpoint.isBlank()) {
            builder.endpointOverride(URI.create(endpoint.trim()));
        }
        return builder.build();
    }

    @Override
    public void publicarDecisao(Coordenacao coord) {
        if (sns == null) {
            return;
        }
        Map<String, Object> evento = montarEvento(coord, estado.idAgencia(), Instant.now());
        fila.execute(() -> publicar(coord.txId, evento));
    }

    private void publicar(String txId, Map<String, Object> evento) {
        try {
            String mensagem = mapper.writeValueAsString(evento);
            sns.publish(p -> p.topicArn(topico).message(mensagem));
            estado.registro().registrar("NUVEM_EVENTO_PUBLICADO", estado.relogio().eventoLocal(),
                    detalhes("txId", txId));
        } catch (JsonProcessingException | RuntimeException erro) {
            estado.registro().registrar("NUVEM_PUBLICACAO_FALHOU", estado.relogio().eventoLocal(),
                    detalhes("txId", txId, "erro", erro.getClass().getSimpleName()));
        }
    }

    /** O evento que vai para o SNS: o mesmo contrato do roteiro (txId, resultado, contas, valor...). */
    static Map<String, Object> montarEvento(Coordenacao coord, int idCoordenador, Instant decididaEm) {
        Operacao debito = operacao(coord, Operacao.DEBITO);
        Operacao credito = operacao(coord, Operacao.CREDITO);
        return detalhes(
                "txId", coord.txId,
                "resultado", coord.decisao,
                "idOrigem", debito.idConta(),
                "idDestino", credito.idConta(),
                "valor", debito.valor(),
                "coordenador", idCoordenador,
                "decididaEm", decididaEm.toString());
    }

    private static Operacao operacao(Coordenacao coord, String tipo) {
        return coord.participantes.stream()
                .map(p -> p.operacao)
                .filter(op -> tipo.equals(op.tipo()))
                .findFirst()
                .orElseThrow();
    }

    /** Fecha a thread e o cliente SNS quando a agencia desliga. */
    @PreDestroy
    public void encerrar() {
        fila.shutdownNow();
        if (sns != null) {
            sns.close();
        }
    }
}
