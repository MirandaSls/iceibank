package br.pucminas.icei.iceibank.agencia.doispc;

import static br.pucminas.icei.iceibank.agencia.controller.ContasController.detalhes;

import br.pucminas.icei.iceibank.agencia.config.ConfigAgencias;
import br.pucminas.icei.iceibank.agencia.model.EstadoAgencia;
import br.pucminas.icei.iceibank.agencia.service.RegistroEventos;
import br.pucminas.icei.iceibank.agencia.service.RelogioVetorial;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.stereotype.Service;

/**
 * Coordenador do Two-Phase Commit. No ICEIBank, quem coordena e a agencia eleita lider pelo
 * Bully. Pontos criticos: a decisao so vale depois de gravada (ponto sem volta); COMMIT so com
 * todos SIM (timeout = NAO); a decisao e reentregue ate todos confirmarem; e o aborto presumido
 * (transacao sem decisao gravada, ou desconhecida, e ABORT).
 */
@Service
public class Coordenador {

    private final EstadoAgencia estado;
    private final TransporteDoisPC transporte;
    private final Falhas falhas;
    private final EventosNuvem nuvem;
    private final RelogioVetorial relogio;
    private final RegistroEventos registro;
    private final AtomicBoolean reentregando = new AtomicBoolean(false);
    private final ExecutorService chamadas = Executors.newCachedThreadPool(tarefa -> {
        Thread thread = new Thread(tarefa, "2pc-coordenador");
        thread.setDaemon(true);
        return thread;
    });

    /** Recebe o estado duravel, o transporte para os participantes, a injecao de falhas e a nuvem. */
    public Coordenador(EstadoAgencia estado, TransporteDoisPC transporte, Falhas falhas, EventosNuvem nuvem) {
        this.estado = estado;
        this.transporte = transporte;
        this.falhas = falhas;
        this.nuvem = nuvem;
        this.relogio = estado.relogio();
        this.registro = estado.registro();
    }

    /** Coordena uma transferencia inteira: fase 1, decisao gravada e fase 2. */
    public ResultadoCoordenacao coordenar(int idOrigem, int idDestino, BigDecimal valor) {
        String txId = UUID.randomUUID().toString();
        Coordenacao coord = Coordenacao.nova(txId, List.of(
                new VotoParticipante(ConfigAgencias.agenciaResponsavel(idOrigem),
                        new Operacao(Operacao.DEBITO, idOrigem, valor)),
                new VotoParticipante(ConfigAgencias.agenciaResponsavel(idDestino),
                        new Operacao(Operacao.CREDITO, idDestino, valor))));
        synchronized (estado) {
            estado.coordenacoes().put(txId, coord);
            estado.salvar();
        }
        registro.registrar("2PC_INICIO", relogio.eventoLocal(),
                detalhes("txId", txId, "idOrigem", idOrigem, "idDestino", idDestino, "valor", valor));

        // FASE 1: pede os votos em paralelo; quem nao responde a tempo vota NAO.
        List<CompletableFuture<RespostaVoto>> votos = coord.participantes.stream()
                .map(p -> CompletableFuture.supplyAsync(() -> pedirVoto(txId, p), chamadas))
                .toList();
        List<RespostaVoto> respostas = votos.stream().map(CompletableFuture::join).toList();
        falhas.falhar(Falhas.COORDENADOR_ANTES_DE_DECIDIR);

        // DECISAO: commit so se TODOS votaram SIM. Gravar e o ponto sem volta.
        synchronized (estado) {
            for (int i = 0; i < respostas.size(); i++) {
                coord.participantes.get(i).voto = respostas.get(i).voto();
                coord.participantes.get(i).motivo = respostas.get(i).motivo();
            }
            boolean todosSim = respostas.stream().allMatch(r -> RespostaVoto.SIM.equals(r.voto()));
            coord.decisao = todosSim ? Coordenacao.COMMIT : Coordenacao.ABORT;
            coord.estado = Coordenacao.DECIDIDA;
            estado.salvar();
        }
        registro.registrar("2PC_DECISAO_" + coord.decisao, relogio.eventoLocal(), detalhes("txId", txId));
        falhas.falhar(Falhas.COORDENADOR_APOS_DECIDIR);
        nuvem.publicarDecisao(coord); // melhor esforco, fora do caminho critico (Parte F)

        // FASE 2
        entregarPendentes(coord);
        return resumo(coord);
    }

    private RespostaVoto pedirVoto(String txId, VotoParticipante p) {
        int[] vetorEnvio = relogio.aoEnviar();
        registro.registrar("2PC_PREPARAR_ENVIADO", vetorEnvio,
                detalhes("txId", txId, "para", p.agencia, "tipo", p.operacao.tipo()));
        try {
            RespostaVoto resposta = transporte.preparar(p.agencia,
                    new PedidoPreparar(txId, p.operacao, estado.idAgencia(), vetorEnvio));
            if (resposta.vetorEnvio() != null) {
                relogio.aoReceber(resposta.vetorEnvio());
            }
            return resposta;
        } catch (AgenciaInacessivelException erro) {
            registro.registrar("2PC_VOTO_TIMEOUT", relogio.eventoLocal(),
                    detalhes("txId", txId, "agencia", p.agencia, "erro", erro.getMessage()));
            return new RespostaVoto(RespostaVoto.NAO, "Agencia " + p.agencia + " nao respondeu a tempo.", null);
        }
    }

    /** Entrega a decisao a quem ainda nao confirmou e conclui a transacao se todos confirmaram. */
    private void entregarPendentes(Coordenacao coord) {
        List<VotoParticipante> pendentes;
        synchronized (estado) {
            pendentes = coord.participantes.stream().filter(p -> !p.confirmou).toList();
        }
        List<CompletableFuture<Boolean>> entregas = pendentes.stream()
                .map(p -> CompletableFuture.supplyAsync(() -> entregarDecisao(coord, p), chamadas))
                .toList();
        List<Boolean> confirmadas = entregas.stream().map(CompletableFuture::join).toList();

        synchronized (estado) {
            for (int i = 0; i < pendentes.size(); i++) {
                if (confirmadas.get(i)) {
                    pendentes.get(i).confirmou = true;
                }
            }
            boolean todosConfirmaram = coord.participantes.stream().allMatch(p -> p.confirmou);
            if (todosConfirmaram && Coordenacao.DECIDIDA.equals(coord.estado)) {
                coord.estado = Coordenacao.CONCLUIDA;
                registro.registrar("2PC_CONCLUIDA", relogio.eventoLocal(),
                        detalhes("txId", coord.txId, "decisao", coord.decisao));
            }
            estado.salvar();
        }
    }

    private boolean entregarDecisao(Coordenacao coord, VotoParticipante p) {
        int[] vetorEnvio = relogio.aoEnviar();
        registro.registrar("2PC_DECISAO_ENVIADA", vetorEnvio,
                detalhes("txId", coord.txId, "para", p.agencia, "decisao", coord.decisao));
        try {
            RespostaDecisao resposta = transporte.decidir(p.agencia,
                    new PedidoDecisao(coord.txId, coord.decisao, vetorEnvio));
            if (resposta.vetorEnvio() != null) {
                relogio.aoReceber(resposta.vetorEnvio());
            }
            return resposta.ok();
        } catch (AgenciaInacessivelException erro) {
            return false; // participante fora do ar: a reentrega periodica tenta de novo
        }
    }

    private ResultadoCoordenacao resumo(Coordenacao coord) {
        synchronized (estado) {
            return new ResultadoCoordenacao(
                    coord.txId,
                    coord.decisao,
                    coord.participantes.stream()
                            .filter(p -> !RespostaVoto.SIM.equals(p.voto))
                            .map(p -> p.motivo)
                            .toList(),
                    coord.participantes.stream().filter(p -> !p.confirmou).map(p -> p.agencia).distinct().toList());
        }
    }

    /** Reentrega periodica: toda transacao DECIDIDA com participante sem confirmar recebe a decisao de novo. */
    public void reentregarPendentes() {
        if (!reentregando.compareAndSet(false, true)) {
            return;
        }
        try {
            List<Coordenacao> decididas;
            synchronized (estado) {
                decididas = estado.coordenacoes().values().stream()
                        .filter(c -> Coordenacao.DECIDIDA.equals(c.estado))
                        .toList();
            }
            decididas.forEach(this::entregarPendentes);
        } finally {
            reentregando.set(false);
        }
    }

    /**
     * Chamado UMA vez ao subir, antes de aceitar requisicoes: toda transacao que ficou na fase 1
     * (sem decisao gravada) vira ABORT - o "aborto presumido".
     */
    @PostConstruct
    public void recuperar() {
        synchronized (estado) {
            boolean mudou = false;
            for (Coordenacao coord : estado.coordenacoes().values()) {
                if (Coordenacao.PREPARANDO.equals(coord.estado)) {
                    coord.decisao = Coordenacao.ABORT;
                    coord.estado = Coordenacao.DECIDIDA;
                    mudou = true;
                    registro.registrar("2PC_ABORTO_PRESUMIDO", relogio.eventoLocal(), detalhes("txId", coord.txId));
                }
            }
            if (mudou) {
                estado.salvar();
            }
        }
    }

    /** Resposta ao participante em duvida. Transacao desconhecida = ABORT (aborto presumido). */
    public RespostaStatus statusDe(String txId) {
        synchronized (estado) {
            Coordenacao coord = estado.coordenacoes().get(txId);
            if (coord == null) {
                return new RespostaStatus(Coordenacao.ABORT, "transacao desconhecida (aborto presumido)");
            }
            if (coord.decisao != null) {
                return new RespostaStatus(coord.decisao, null);
            }
            return new RespostaStatus(RespostaStatus.EM_ANDAMENTO, null);
        }
    }

    /** Quantas transacoes coordenadas ainda nao terminaram (usado pelo GET /saude). */
    public long pendentes() {
        synchronized (estado) {
            return estado.coordenacoes().values().stream()
                    .filter(c -> !Coordenacao.CONCLUIDA.equals(c.estado))
                    .count();
        }
    }

    /** Encerra as threads das chamadas paralelas quando a agencia desliga. */
    @PreDestroy
    public void encerrar() {
        chamadas.shutdownNow();
    }
}
