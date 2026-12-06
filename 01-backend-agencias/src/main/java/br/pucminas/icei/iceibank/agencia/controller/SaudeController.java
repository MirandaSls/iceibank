package br.pucminas.icei.iceibank.agencia.controller;

import br.pucminas.icei.iceibank.agencia.doispc.Coordenador;
import br.pucminas.icei.iceibank.agencia.doispc.Participante;
import br.pucminas.icei.iceibank.agencia.model.EstadoAgencia;
import br.pucminas.icei.iceibank.agencia.service.BullyService;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Funcionalidade adicional do Sprint 4: {@code GET /saude}, usado pelo healthcheck do
 * docker-compose. Publico (sem JWT nem token interno) e barato: nao chama outras agencias.
 * Alem de "estou de pe", mostra quem e a lider e quantas transacoes 2PC estao abertas.
 */
@RestController
public class SaudeController {

    private final EstadoAgencia estado;
    private final BullyService bully;
    private final Coordenador coordenador;
    private final Participante participante;

    /** Recebe o estado, o Bully e os dois papeis do 2PC para montar o resumo. */
    public SaudeController(EstadoAgencia estado, BullyService bully, Coordenador coordenador,
            Participante participante) {
        this.estado = estado;
        this.bully = bully;
        this.coordenador = coordenador;
        this.participante = participante;
    }

    /** GET /saude: 200 sempre que a agencia esta aceitando requisicoes (ja passou pela recuperacao). */
    @GetMapping("/saude")
    public Map<String, Object> saude() {
        Map<String, Object> corpo = new LinkedHashMap<>();
        corpo.put("status", "UP");
        corpo.put("agencia", estado.idAgencia());
        corpo.put("liderAtual", bully.obterLiderAtual());
        corpo.put("contas", estado.contas().size());
        corpo.put("coordenacoesAbertas", coordenador.pendentes());
        corpo.put("participacoesEmDuvida", participante.emDuvida());
        return corpo;
    }
}
