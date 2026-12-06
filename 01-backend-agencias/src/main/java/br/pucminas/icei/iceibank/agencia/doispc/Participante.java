package br.pucminas.icei.iceibank.agencia.doispc;

import static br.pucminas.icei.iceibank.agencia.controller.ContasController.detalhes;

import br.pucminas.icei.iceibank.agencia.model.Conta;
import br.pucminas.icei.iceibank.agencia.model.EstadoAgencia;
import br.pucminas.icei.iceibank.agencia.service.RegistroEventos;
import br.pucminas.icei.iceibank.agencia.service.RelogioVetorial;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.stereotype.Service;

/**
 * Participante do Two-Phase Commit: a agencia dona da conta de origem (DEBITO) ou de destino
 * (CREDITO). Regras: so vota SIM se tem certeza de que consegue aplicar; grava a promessa em
 * disco ANTES de responder; tudo idempotente; depois do SIM nao decide sozinho.
 */
@Service
public class Participante {

    private final EstadoAgencia estado;
    private final TransporteDoisPC transporte;
    private final Falhas falhas;
    private final RelogioVetorial relogio;
    private final RegistroEventos registro;
    private final Set<String> avisouBloqueio = new HashSet<>();
    private final AtomicBoolean resolvendo = new AtomicBoolean(false);

    /** Recebe o estado duravel, o transporte (para consultar o coordenador) e a injecao de falhas. */
    public Participante(EstadoAgencia estado, TransporteDoisPC transporte, Falhas falhas) {
        this.estado = estado;
        this.transporte = transporte;
        this.falhas = falhas;
        this.relogio = estado.relogio();
        this.registro = estado.registro();
    }

    /** FASE 1: vota SIM (reservando e gravando a promessa) ou NAO (com motivo). */
    public RespostaVoto preparar(PedidoPreparar pedido) {
        if (pedido.vetorEnvio() != null) {
            relogio.aoReceber(pedido.vetorEnvio());
        }
        Operacao op = pedido.operacao();
        String chave = Participacao.chave(pedido.txId(), op.tipo());

        synchronized (estado) {
            Participacao existente = estado.participacoes().get(chave);
            if (existente != null) {
                // idempotencia: o coordenador pode repetir a pergunta
                String voto = Participacao.ABORTADO.equals(existente.estado()) ? RespostaVoto.NAO : RespostaVoto.SIM;
                return new RespostaVoto(voto, existente.motivo(), relogio.aoEnviar());
            }

            Conta conta = estado.contas().get(op.idConta());
            String motivo = null;
            if (conta == null) {
                motivo = "Conta " + op.idConta() + " nao encontrada nesta agencia.";
            } else if (Operacao.DEBITO.equals(op.tipo()) && !conta.temSaldoPara(op.valor())) {
                motivo = "Saldo insuficiente.";
            }

            int coordenador = pedido.coordenador() == null ? -1 : pedido.coordenador();
            if (motivo != null) {
                estado.participacoes().put(chave,
                        new Participacao(pedido.txId(), coordenador, op, Participacao.ABORTADO, motivo));
                estado.salvar();
                registro.registrar("2PC_VOTO_NAO", relogio.eventoLocal(),
                        detalhes("txId", pedido.txId(), "tipo", op.tipo(), "motivo", motivo));
                return new RespostaVoto(RespostaVoto.NAO, motivo, relogio.aoEnviar());
            }

            if (Operacao.DEBITO.equals(op.tipo())) {
                conta.reservar(op.valor()); // dinheiro "travado", ainda nao debitado
            }
            estado.participacoes().put(chave,
                    new Participacao(pedido.txId(), coordenador, op, Participacao.PREPARADO, null));
            estado.salvar(); // promessa duravel ANTES de responder SIM
            registro.registrar("2PC_VOTO_SIM", relogio.eventoLocal(), detalhes(
                    "txId", pedido.txId(), "tipo", op.tipo(), "idConta", op.idConta(), "valor", op.valor()));
            falhas.falhar(Falhas.PARTICIPANTE_APOS_VOTAR);
            return new RespostaVoto(RespostaVoto.SIM, null, relogio.aoEnviar());
        }
    }

    /** FASE 2: aplica (COMMIT) ou descarta (ABORT) tudo que prometeu nesta transacao. Idempotente. */
    public RespostaDecisao decidir(PedidoDecisao pedido) {
        if (pedido.vetorEnvio() != null) {
            relogio.aoReceber(pedido.vetorEnvio());
        }
        boolean commit = Coordenacao.COMMIT.equals(pedido.decisao());

        synchronized (estado) {
            List<String> minhas = estado.participacoes().entrySet().stream()
                    .filter(e -> e.getValue().txId().equals(pedido.txId()))
                    .map(java.util.Map.Entry::getKey)
                    .toList();
            if (minhas.isEmpty()) {
                if (!commit) {
                    return new RespostaDecisao(true, null, relogio.aoEnviar());
                }
                return new RespostaDecisao(false, "Transacao desconhecida por este participante.", relogio.aoEnviar());
            }

            String estadoFinal = commit ? Participacao.COMMITADO : Participacao.ABORTADO;
            boolean conflitante = minhas.stream()
                    .map(chave -> estado.participacoes().get(chave).estado())
                    .anyMatch(e -> !Participacao.PREPARADO.equals(e) && !estadoFinal.equals(e));
            if (conflitante) {
                // Ja aplicou a decisao oposta (ex.: aborto presumido antes de um COMMIT manual).
                // Aceitar calado esconderia uma violacao do protocolo.
                registro.registrar("2PC_DECISAO_CONFLITANTE", relogio.eventoLocal(),
                        detalhes("txId", pedido.txId(), "recebida", pedido.decisao()));
                return new RespostaDecisao(false,
                        "Decisao " + pedido.decisao() + " conflita com a ja aplicada nesta transacao.", relogio.aoEnviar());
            }

            falhas.falhar(Falhas.PARTICIPANTE_ANTES_DE_APLICAR);
            for (String chave : minhas) {
                Participacao p = estado.participacoes().get(chave);
                if (!Participacao.PREPARADO.equals(p.estado())) {
                    continue; // ja aplicada: reentrega da mesma decisao
                }
                Conta conta = estado.contas().get(p.operacao().idConta());
                boolean debito = Operacao.DEBITO.equals(p.operacao().tipo());
                if (commit) {
                    if (debito) {
                        conta.efetivarDebitoReservado(p.operacao().valor());
                    } else {
                        conta.creditar(p.operacao().valor());
                    }
                } else if (debito) {
                    conta.liberarReserva(p.operacao().valor());
                }
                estado.participacoes().put(chave,
                        p.comEstado(commit ? Participacao.COMMITADO : Participacao.ABORTADO));
                registro.registrar("2PC_" + pedido.decisao() + "_APLICADO", relogio.eventoLocal(), detalhes(
                        "txId", p.txId(), "tipo", p.operacao().tipo(), "idConta", p.operacao().idConta(),
                        "valor", p.operacao().valor()));
            }
            estado.salvar(); // saldo, reserva e estado mudam juntos, de forma atomica
            return new RespostaDecisao(true, null, relogio.aoEnviar());
        }
    }

    /**
     * Votou SIM e a decisao nao chegou: "em duvida". Pergunta ao coordenador de cada transacao
     * PREPARADA; enquanto ele nao responder, a reserva continua presa (o bloqueio do 2PC).
     */
    public void resolverEmDuvida() {
        if (!resolvendo.compareAndSet(false, true)) {
            return;
        }
        try {
            List<Participacao> emDuvida;
            synchronized (estado) {
                emDuvida = estado.participacoes().values().stream()
                        .filter(p -> Participacao.PREPARADO.equals(p.estado()))
                        .toList();
            }
            Set<String> consultadas = new HashSet<>();
            for (Participacao p : emDuvida) {
                if (consultadas.add(p.txId())) {
                    consultarCoordenador(p);
                }
            }
        } finally {
            resolvendo.set(false);
        }
    }

    private void consultarCoordenador(Participacao p) {
        try {
            String decisao = transporte.status(p.coordenador(), p.txId()).decisao();
            if (Coordenacao.COMMIT.equals(decisao) || Coordenacao.ABORT.equals(decisao)) {
                registro.registrar("2PC_RESOLVIDA_POR_CONSULTA", relogio.eventoLocal(),
                        detalhes("txId", p.txId(), "decisao", decisao, "coordenador", p.coordenador()));
                decidir(new PedidoDecisao(p.txId(), decisao, null));
                synchronized (avisouBloqueio) {
                    avisouBloqueio.remove(p.txId());
                }
            }
        } catch (AgenciaInacessivelException erro) {
            boolean primeiraVez;
            synchronized (avisouBloqueio) {
                primeiraVez = avisouBloqueio.add(p.txId());
            }
            if (primeiraVez) {
                registro.registrar("2PC_BLOQUEADA_AGUARDANDO_COORDENADOR", relogio.eventoLocal(),
                        detalhes("txId", p.txId(), "coordenador", p.coordenador()));
            }
        }
    }

    /** Quantas promessas estao em duvida agora (usado pelo GET /saude). */
    public long emDuvida() {
        synchronized (estado) {
            return estado.participacoes().values().stream()
                    .filter(p -> Participacao.PREPARADO.equals(p.estado()))
                    .count();
        }
    }
}
