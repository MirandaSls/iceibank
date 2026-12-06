package br.pucminas.icei.iceibank.agencia.controller;

import static br.pucminas.icei.iceibank.agencia.controller.ContasController.detalhes;

import br.pucminas.icei.iceibank.agencia.doispc.AgenciaInacessivelException;
import br.pucminas.icei.iceibank.agencia.doispc.Coordenacao;
import br.pucminas.icei.iceibank.agencia.doispc.Coordenador;
import br.pucminas.icei.iceibank.agencia.doispc.ResultadoCoordenacao;
import br.pucminas.icei.iceibank.agencia.doispc.TransporteDoisPC;
import br.pucminas.icei.iceibank.agencia.doispc.TransporteDoisPC.RespostaEncaminhada;
import br.pucminas.icei.iceibank.agencia.dto.Erro;
import br.pucminas.icei.iceibank.agencia.dto.TransferenciaRequest;
import br.pucminas.icei.iceibank.agencia.model.EstadoAgencia;
import br.pucminas.icei.iceibank.agencia.model.EstadoAgencia.ResultadoTransferencia;
import br.pucminas.icei.iceibank.agencia.service.BullyService;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * Transferencias (Sprint 4): toda transferencia, entre agencias ou na mesma agencia, passa pelo
 * Two-Phase Commit. Qualquer agencia recebe o pedido; quem coordena e SEMPRE a lider do Bully.
 *
 * <p>Respostas: 200 COMMIT; 422 ABORT (com os motivos); 503 sem lider ou lider inacessivel.
 */
@RestController
public class TransferenciasController {

    private final EstadoAgencia estado;
    private final BullyService bully;
    private final Coordenador coordenador;
    private final TransporteDoisPC transporte;

    /** Recebe o estado, o Bully (quem e a lider), o coordenador local e o transporte para a lider. */
    public TransferenciasController(EstadoAgencia estado, BullyService bully, Coordenador coordenador,
            TransporteDoisPC transporte) {
        this.estado = estado;
        this.bully = bully;
        this.coordenador = coordenador;
        this.transporte = transporte;
    }

    /**
     * POST /transferencias (rota publica, com JWT).
     *
     * <p>Aceita o cabecalho opcional {@code Idempotency-Key} (funcionalidade adicional do
     * Sprint 1): com ele, reenviar a mesma requisicao devolve o resultado da primeira tentativa
     * em vez de transferir de novo.
     */
    @PostMapping("/transferencias")
    public ResponseEntity<?> transferir(
            @RequestHeader(value = "Idempotency-Key", required = false) String chaveIdempotencia,
            @RequestBody TransferenciaRequest requisicao) {

        if (chaveIdempotencia == null || chaveIdempotencia.isBlank()) {
            return executarTransferencia(requisicao);
        }

        String chave = chaveIdempotencia.trim();
        String impressaoDigital = impressaoDigital(requisicao);

        synchronized (estado.chavesDeIdempotencia()) {
            ResultadoTransferencia jaProcessada = estado.chavesDeIdempotencia().get(chave);
            if (jaProcessada != null) {
                if (!jaProcessada.impressaoDigital().equals(impressaoDigital)) {
                    estado.registro().registrar("IDEMPOTENCIA_CHAVE_REUTILIZADA",
                            estado.relogio().eventoLocal(), detalhes("chave", chave));
                    return ResponseEntity.status(HttpStatus.CONFLICT).body(new Erro(
                            "Chave de idempotencia ja usada para uma transferencia diferente."));
                }
                estado.registro().registrar("TRANSFERENCIA_REPETIDA_IGNORADA",
                        estado.relogio().eventoLocal(), detalhes("chave", chave));
                return ResponseEntity.status(jaProcessada.status())
                        .header("Idempotency-Replayed", "true")
                        .body(jaProcessada.corpo());
            }

            ResponseEntity<?> resposta = executarTransferencia(requisicao);
            // 503 = nada decidido: o cliente pode tentar de novo com a mesma chave.
            if (resposta.getStatusCode().value() != HttpStatus.SERVICE_UNAVAILABLE.value()) {
                estado.chavesDeIdempotencia().put(chave,
                        new ResultadoTransferencia(impressaoDigital, resposta.getStatusCode().value(),
                                resposta.getBody()));
            }
            return resposta;
        }
    }

    /**
     * POST /2pc/coordenar (rota interna, com token): uma agencia que nao e a lider repassa a
     * transferencia para ca. 409 se esta agencia nao for (mais) a lider.
     */
    @PostMapping("/2pc/coordenar")
    public ResponseEntity<?> coordenarARequisicao(@RequestBody TransferenciaRequest requisicao) {
        ResponseEntity<?> invalida = validar(requisicao);
        if (invalida != null) {
            return invalida;
        }
        Integer lider = bully.obterLiderAtual();
        if (lider == null || lider != estado.idAgencia()) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(new Erro("Esta agencia nao e a lider."));
        }
        return coordenarAqui(requisicao);
    }

    /** Valida, descobre a lider e coordena aqui (se for a lider) ou encaminha para ela. */
    private ResponseEntity<?> executarTransferencia(TransferenciaRequest requisicao) {
        ResponseEntity<?> invalida = validar(requisicao);
        if (invalida != null) {
            return invalida;
        }
        Integer lider = bully.obterLiderAtual();
        if (lider == null) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(new Erro("Sem lider eleita no momento. Tente novamente em alguns segundos."));
        }
        if (lider == estado.idAgencia()) {
            return coordenarAqui(requisicao);
        }

        Map<String, Object> corpo = detalhes(
                "idOrigem", requisicao.idOrigem(), "idDestino", requisicao.idDestino(), "valor", requisicao.valor());
        try {
            RespostaEncaminhada resposta = transporte.encaminharCoordenacao(lider, corpo);
            return ResponseEntity.status(resposta.status()).body(resposta.corpo());
        } catch (AgenciaInacessivelException erro) {
            estado.registro().registrar("2PC_COORDENADOR_INACESSIVEL", estado.relogio().eventoLocal(),
                    detalhes("lider", lider, "erro", erro.getMessage()));
            // Nao da para dizer "nada foi aplicado": a lider pode ter caido DEPOIS de gravar COMMIT
            // (cenario 4 da Parte D). O resultado real aparece no saldo / comprovante.
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(new Erro(
                    "Coordenador (Agencia " + lider + ") indisponivel. O resultado e incerto: consulte o "
                            + "saldo antes de tentar de novo."));
        }
    }

    private ResponseEntity<?> coordenarAqui(TransferenciaRequest requisicao) {
        ResultadoCoordenacao r = coordenador.coordenar(
                requisicao.idOrigem(), requisicao.idDestino(), requisicao.valor());
        Map<String, Object> corpo = new LinkedHashMap<>();
        corpo.put("txId", r.txId());
        corpo.put("resultado", r.resultado());
        corpo.put("motivos", r.motivos());
        corpo.put("pendentesDeConfirmacao", r.pendentesDeConfirmacao());
        corpo.put("coordenador", estado.idAgencia());
        if (Coordenacao.COMMIT.equals(r.resultado())) {
            corpo.put("mensagem", "Transferencia concluida (2PC, coordenada pela Agencia " + estado.idAgencia() + ").");
            return ResponseEntity.ok(corpo);
        }
        corpo.put("erro", "Transferencia abortada: " + String.join(" ", r.motivos()));
        return ResponseEntity.unprocessableEntity().body(corpo);
    }

    private static ResponseEntity<?> validar(TransferenciaRequest requisicao) {
        if (requisicao == null || requisicao.idOrigem() == null || requisicao.idDestino() == null
                || requisicao.valor() == null || requisicao.valor().signum() <= 0) {
            return ResponseEntity.badRequest()
                    .body(new Erro("Informe idOrigem, idDestino e um valor maior que zero."));
        }
        if (requisicao.idOrigem().equals(requisicao.idDestino())) {
            return ResponseEntity.badRequest().body(new Erro("Origem e destino nao podem ser a mesma conta."));
        }
        if (requisicao.idOrigem() < 0 || requisicao.idDestino() < 0) {
            return ResponseEntity.badRequest().body(new Erro("Ids de conta nao podem ser negativos."));
        }
        return null;
    }

    /**
     * Gera uma "impressao digital" do corpo da transferencia (origem|destino|valor). Serve para
     * saber se uma Idempotency-Key repetida veio com a MESMA transferencia ou com outra.
     */
    private static String impressaoDigital(TransferenciaRequest requisicao) {
        return requisicao.idOrigem() + "|" + requisicao.idDestino() + "|"
                + (requisicao.valor() == null ? "null" : requisicao.valor().stripTrailingZeros().toPlainString());
    }
}
