package br.pucminas.icei.iceibank.agencia;

import br.pucminas.icei.iceibank.agencia.doispc.AgenciaInacessivelException;
import br.pucminas.icei.iceibank.agencia.doispc.Coordenador;
import br.pucminas.icei.iceibank.agencia.doispc.Falhas;
import br.pucminas.icei.iceibank.agencia.doispc.Participante;
import br.pucminas.icei.iceibank.agencia.doispc.PedidoDecisao;
import br.pucminas.icei.iceibank.agencia.doispc.PedidoPreparar;
import br.pucminas.icei.iceibank.agencia.doispc.RespostaDecisao;
import br.pucminas.icei.iceibank.agencia.doispc.RespostaStatus;
import br.pucminas.icei.iceibank.agencia.doispc.RespostaVoto;
import br.pucminas.icei.iceibank.agencia.doispc.TransporteDoisPC;
import br.pucminas.icei.iceibank.agencia.model.EstadoAgencia;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * Troca o HTTP do 2PC por chamadas em memoria: a Agencia 0 (a do contexto Spring) fala com ela
 * mesma direto; a Agencia 1 e simulada por um Participante com estado proprio; a Agencia 2 so
 * aparece como lider remota, devolvendo a resposta configurada no teste.
 */
@TestConfiguration
public class DoisPCDeTeste {

    @Bean
    @Primary
    public RedeEmMemoria redeEmMemoria(ObjectProvider<Participante> local, ObjectProvider<Coordenador> coordenador) {
        return new RedeEmMemoria(local, coordenador);
    }

    public static class RedeEmMemoria implements TransporteDoisPC {

        private final ObjectProvider<Participante> local;
        private final ObjectProvider<Coordenador> coordenador;
        private EstadoAgencia estadoAgencia1;
        private Participante agencia1;
        private RespostaEncaminhada respostaDaLider;
        private final List<Map<String, Object>> encaminhadas = new ArrayList<>();

        RedeEmMemoria(ObjectProvider<Participante> local, ObjectProvider<Coordenador> coordenador) {
            this.local = local;
            this.coordenador = coordenador;
        }

        /** Recria a Agencia 1 vazia (estado em disco proprio) antes de cada teste. */
        public synchronized EstadoAgencia reiniciarAgencia1(String pasta) {
            estadoAgencia1 = new EstadoAgencia(1, pasta);
            agencia1 = new Participante(estadoAgencia1, this, Falhas.desligadas(Paths.get(pasta), 1));
            respostaDaLider = null;
            encaminhadas.clear();
            return estadoAgencia1;
        }

        /** Configura o que a lider remota (Agencia 2) responde; null = lider fora do ar. */
        public synchronized void liderRemotaResponde(RespostaEncaminhada resposta) {
            respostaDaLider = resposta;
        }

        public synchronized List<Map<String, Object>> encaminhadas() {
            return List.copyOf(encaminhadas);
        }

        private Participante participante(int agencia) {
            if (agencia == 0) {
                return local.getObject();
            }
            if (agencia == 1 && agencia1 != null) {
                return agencia1;
            }
            throw new AgenciaInacessivelException("agencia " + agencia + " fora do ar");
        }

        @Override
        public RespostaVoto preparar(int agencia, PedidoPreparar pedido) {
            return participante(agencia).preparar(pedido);
        }

        @Override
        public RespostaDecisao decidir(int agencia, PedidoDecisao pedido) {
            return participante(agencia).decidir(pedido);
        }

        @Override
        public RespostaStatus status(int agencia, String txId) {
            if (agencia == 0) {
                return coordenador.getObject().statusDe(txId);
            }
            throw new AgenciaInacessivelException("agencia " + agencia + " fora do ar");
        }

        @Override
        public synchronized RespostaEncaminhada encaminharCoordenacao(int agencia, Map<String, Object> corpo) {
            encaminhadas.add(corpo);
            if (respostaDaLider == null) {
                throw new AgenciaInacessivelException("lider fora do ar");
            }
            return respostaDaLider;
        }
    }
}
