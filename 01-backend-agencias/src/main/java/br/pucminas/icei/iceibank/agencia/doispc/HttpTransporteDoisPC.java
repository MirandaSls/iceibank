package br.pucminas.icei.iceibank.agencia.doispc;

import br.pucminas.icei.iceibank.agencia.config.ConfigAgencias;
import br.pucminas.icei.iceibank.agencia.security.TokenInternoFilter;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Transporte real do 2PC: HTTP para as rotas internas das outras agencias, sempre com o cabecalho
 * {@code x-token-interno} e com timeout curto (estourar o prazo = agencia inacessivel = voto NAO).
 */
@Component
public class HttpTransporteDoisPC implements TransporteDoisPC {

    private static final int HTTP_CONFLITO = 409;
    /** A lider faz as duas fases inteiras antes de responder: prazo maior que o de uma chamada. */
    private static final Duration TIMEOUT_ENCAMINHAMENTO = Duration.ofSeconds(15);

    private final ObjectMapper mapper;
    private final String token;
    private final Duration timeout;
    private final HttpClient cliente;

    /** Le o segredo compartilhado e o timeout das chamadas (ICEIBANK_2PC_TIMEOUT_MS, padrao 2000). */
    public HttpTransporteDoisPC(ObjectMapper mapper,
            @Value("${iceibank.token-interno:}") String token,
            @Value("${iceibank.2pc.timeout-ms:2000}") long timeoutMs) {
        this.mapper = mapper;
        this.token = token;
        this.timeout = Duration.ofMillis(timeoutMs);
        // HTTP/1.1 explicito: o padrao do HttpClient tenta upgrade para h2c, que o Tomcat nao faz,
        // e a negociacao atrasava respostas alem do timeout do 2PC (voto virava NAO por engano).
        this.cliente = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(timeout)
                .build();
    }

    @Override
    public RespostaVoto preparar(int agencia, PedidoPreparar pedido) {
        HttpResponse<String> resposta = enviar(post(agencia, "/2pc/preparar", pedido, timeout));
        exigirSucesso(agencia, resposta);
        return ler(resposta, RespostaVoto.class);
    }

    @Override
    public RespostaDecisao decidir(int agencia, PedidoDecisao pedido) {
        HttpResponse<String> resposta = enviar(post(agencia, "/2pc/decidir", pedido, timeout));
        if (resposta.statusCode() != HTTP_CONFLITO) {
            exigirSucesso(agencia, resposta);
        }
        return ler(resposta, RespostaDecisao.class);
    }

    @Override
    public RespostaStatus status(int agencia, String txId) {
        HttpRequest requisicao = base(agencia, "/2pc/status/" + txId, timeout).GET().build();
        HttpResponse<String> resposta = enviar(requisicao);
        exigirSucesso(agencia, resposta);
        return ler(resposta, RespostaStatus.class);
    }

    @Override
    public RespostaEncaminhada encaminharCoordenacao(int agencia, Map<String, Object> corpo) {
        HttpResponse<String> resposta = enviar(post(agencia, "/2pc/coordenar", corpo, TIMEOUT_ENCAMINHAMENTO));
        return new RespostaEncaminhada(resposta.statusCode(), ler(resposta, Object.class));
    }

    private HttpRequest.Builder base(int agencia, String caminho, Duration prazo) {
        if (agencia < 0 || agencia >= ConfigAgencias.NUMERO_AGENCIAS) {
            throw new AgenciaInacessivelException("Agencia " + agencia + " nao existe.");
        }
        return HttpRequest.newBuilder(URI.create(ConfigAgencias.urlDaAgencia(agencia) + caminho))
                .timeout(prazo)
                .header(TokenInternoFilter.CABECALHO, token);
    }

    private HttpRequest post(int agencia, String caminho, Object corpo, Duration prazo) {
        try {
            return base(agencia, caminho, prazo)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(corpo)))
                    .build();
        } catch (IOException e) {
            throw new IllegalStateException("Falha ao serializar a mensagem do 2PC.", e);
        }
    }

    private HttpResponse<String> enviar(HttpRequest requisicao) {
        try {
            return cliente.send(requisicao, HttpResponse.BodyHandlers.ofString());
        } catch (IOException erro) {
            throw new AgenciaInacessivelException(requisicao.uri() + " nao respondeu: " + erro.getMessage(), erro);
        } catch (InterruptedException erro) {
            Thread.currentThread().interrupt();
            throw new AgenciaInacessivelException("Chamada interrompida: " + requisicao.uri(), erro);
        }
    }

    private static void exigirSucesso(int agencia, HttpResponse<String> resposta) {
        if (resposta.statusCode() < 200 || resposta.statusCode() >= 300) {
            throw new AgenciaInacessivelException(
                    "Agencia " + agencia + " respondeu " + resposta.statusCode() + ": " + resposta.body());
        }
    }

    private <T> T ler(HttpResponse<String> resposta, Class<T> tipo) {
        try {
            return mapper.readValue(resposta.body(), tipo);
        } catch (IOException e) {
            throw new AgenciaInacessivelException("Resposta invalida de " + resposta.uri(), e);
        }
    }
}
