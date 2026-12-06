package br.pucminas.icei.iceibank.agencia.controller;

import br.pucminas.icei.iceibank.agencia.doispc.Coordenador;
import br.pucminas.icei.iceibank.agencia.doispc.Participante;
import br.pucminas.icei.iceibank.agencia.doispc.PedidoDecisao;
import br.pucminas.icei.iceibank.agencia.doispc.PedidoPreparar;
import br.pucminas.icei.iceibank.agencia.doispc.RespostaDecisao;
import br.pucminas.icei.iceibank.agencia.doispc.RespostaStatus;
import br.pucminas.icei.iceibank.agencia.doispc.RespostaVoto;
import br.pucminas.icei.iceibank.agencia.dto.Erro;
import br.pucminas.icei.iceibank.agencia.model.EstadoAgencia;
import java.util.ArrayList;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Rotas internas do Two-Phase Commit, chamadas apenas por outras agencias (todas exigem o
 * cabecalho {@code x-token-interno}, ver TokenInternoFilter). {@code POST /2pc/coordenar} fica no
 * TransferenciasController.
 */
@RestController
@RequestMapping("/2pc")
public class DoisPCController {

    private final Participante participante;
    private final Coordenador coordenador;
    private final EstadoAgencia estado;

    /** Recebe o participante, o coordenador e o estado (para listar as transacoes). */
    public DoisPCController(Participante participante, Coordenador coordenador, EstadoAgencia estado) {
        this.participante = participante;
        this.coordenador = coordenador;
        this.estado = estado;
    }

    /** POST /2pc/preparar: fase 1, o coordenador pede o voto. */
    @PostMapping("/preparar")
    public ResponseEntity<?> preparar(@RequestBody PedidoPreparar pedido) {
        if (pedido == null || pedido.txId() == null || pedido.operacao() == null
                || pedido.operacao().tipo() == null || pedido.operacao().valor() == null) {
            return ResponseEntity.badRequest().body(new Erro("Informe txId e operacao (tipo, idConta, valor)."));
        }
        RespostaVoto voto = participante.preparar(pedido);
        return ResponseEntity.ok(voto);
    }

    /** POST /2pc/decidir: fase 2, aplica COMMIT ou ABORT. 409 se pedirem COMMIT de algo desconhecido. */
    @PostMapping("/decidir")
    public ResponseEntity<?> decidir(@RequestBody PedidoDecisao pedido) {
        if (pedido == null || pedido.txId() == null
                || !("COMMIT".equals(pedido.decisao()) || "ABORT".equals(pedido.decisao()))) {
            return ResponseEntity.badRequest().body(new Erro("Informe txId e decisao (COMMIT ou ABORT)."));
        }
        RespostaDecisao resposta = participante.decidir(pedido);
        return ResponseEntity.status(resposta.ok() ? HttpStatus.OK : HttpStatus.CONFLICT).body(resposta);
    }

    /** GET /2pc/status/{txId}: o participante em duvida pergunta a decisao ao coordenador. */
    @GetMapping("/status/{txId}")
    public RespostaStatus status(@PathVariable String txId) {
        return coordenador.statusDe(txId);
    }

    /** GET /2pc/transacoes: tudo que esta agencia sabe (usado pelo transacoes.js). */
    @GetMapping("/transacoes")
    public Map<String, Object> transacoes() {
        synchronized (estado) {
            return Map.of(
                    "agencia", estado.idAgencia(),
                    "coordenacoes", new ArrayList<>(estado.coordenacoes().values()),
                    "participacoes", new ArrayList<>(estado.participacoes().values()),
                    "vetor", estado.relogio().vetor());
        }
    }
}
