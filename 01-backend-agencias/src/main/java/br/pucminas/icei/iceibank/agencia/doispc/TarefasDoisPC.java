package br.pucminas.icei.iceibank.agencia.doispc;

import jakarta.annotation.PreDestroy;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Tarefas periodicas do 2PC, iniciadas so depois do servidor estar escutando: o participante
 * resolve suas duvidas e o coordenador reentrega decisoes nao confirmadas.
 */
@Component
public class TarefasDoisPC {

    private final Participante participante;
    private final Coordenador coordenador;
    private final boolean habilitadas;
    private final long intervaloMs;
    private final ScheduledExecutorService agenda = Executors.newScheduledThreadPool(2, tarefa -> {
        Thread thread = new Thread(tarefa, "2pc-tarefas");
        thread.setDaemon(true);
        return thread;
    });

    /** Intervalo configuravel (ICEIBANK_2PC_INTERVALO_MS, padrao 3000); desligadas nos testes. */
    public TarefasDoisPC(Participante participante, Coordenador coordenador,
            @Value("${iceibank.2pc.tarefas-habilitadas:true}") boolean habilitadas,
            @Value("${iceibank.2pc.intervalo-ms:3000}") long intervaloMs) {
        this.participante = participante;
        this.coordenador = coordenador;
        this.habilitadas = habilitadas;
        this.intervaloMs = intervaloMs;
    }

    /** Agenda as duas tarefas assim que a agencia esta pronta para receber requisicoes. */
    @EventListener(ApplicationReadyEvent.class)
    public void aoSubir() {
        if (!habilitadas) {
            return;
        }
        agenda.scheduleWithFixedDelay(() -> rodar(participante::resolverEmDuvida), 0, intervaloMs, TimeUnit.MILLISECONDS);
        agenda.scheduleWithFixedDelay(() -> rodar(coordenador::reentregarPendentes), intervaloMs, intervaloMs,
                TimeUnit.MILLISECONDS);
    }

    /** Uma excecao escapando de uma tarefa agendada cancelaria todas as execucoes seguintes. */
    private static void rodar(Runnable tarefa) {
        try {
            tarefa.run();
        } catch (RuntimeException erro) {
            System.err.println("[2pc] tarefa periodica falhou: " + erro.getMessage());
        }
    }

    /** Para as tarefas quando a agencia desliga. */
    @PreDestroy
    public void encerrar() {
        agenda.shutdownNow();
    }
}
