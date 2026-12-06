package br.pucminas.icei.iceibank.agencia.doispc;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Simula a rede entre as agencias nos testes: cada chamada vai direto ao objeto da agencia de
 * destino, sem HTTP. Uma agencia marcada como "fora" faz a chamada falhar, como um timeout.
 */
class RedeFalsa implements TransporteDoisPC {

    private final Map<Integer, Participante> participantes = new HashMap<>();
    private final Map<Integer, Coordenador> coordenadores = new HashMap<>();
    private final Set<Integer> fora = new HashSet<>();

    void registrar(int agencia, Participante participante) {
        participantes.put(agencia, participante);
    }

    void registrarCoordenador(int agencia, Coordenador coordenador) {
        coordenadores.put(agencia, coordenador);
    }

    void derrubar(int agencia) {
        fora.add(agencia);
    }

    void religar(int agencia) {
        fora.remove(agencia);
    }

    private void exigirNoAr(int agencia) {
        if (fora.contains(agencia) || !participantes.containsKey(agencia) && !coordenadores.containsKey(agencia)) {
            throw new AgenciaInacessivelException("agencia " + agencia + " fora do ar");
        }
    }

    @Override
    public RespostaVoto preparar(int agencia, PedidoPreparar pedido) {
        exigirNoAr(agencia);
        return participantes.get(agencia).preparar(pedido);
    }

    @Override
    public RespostaDecisao decidir(int agencia, PedidoDecisao pedido) {
        exigirNoAr(agencia);
        return participantes.get(agencia).decidir(pedido);
    }

    @Override
    public RespostaStatus status(int agencia, String txId) {
        exigirNoAr(agencia);
        return coordenadores.get(agencia).statusDe(txId);
    }

    @Override
    public RespostaEncaminhada encaminharCoordenacao(int agencia, Map<String, Object> corpo) {
        throw new UnsupportedOperationException("nao usado nos testes de servico");
    }
}
