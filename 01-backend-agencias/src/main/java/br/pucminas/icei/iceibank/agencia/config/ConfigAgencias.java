package br.pucminas.icei.iceibank.agencia.config;

import java.util.List;

/**
 * Particionamento do ICEIBank: cada conta pertence a exatamente uma agencia
 * (particao, nao replicacao). A agencia dona de uma conta e dada por
 * {@code id_conta % NUMERO_AGENCIAS}.
 */
public final class ConfigAgencias {

    /** OFFSET pessoal (dois ultimos digitos da matricula/RA), evita colisao de portas no laboratorio. */
    public static final int OFFSET = 45;

    public static final int NUMERO_AGENCIAS = 3;

    /**
     * Porta base das agencias. O roteiro sugere {@code 4000 + OFFSET}, mas com OFFSET 45 isso
     * daria a porta 4045, que Chrome e Firefox bloqueiam por padrao (porta reservada ao servico
     * {@code lockd}): o navegador recusa a requisicao com ERR_UNSAFE_PORT e o frontend nunca
     * conseguiria falar com a Agencia 0. Por isso a base parte de 4100, mantendo o OFFSET
     * pessoal como diferenciador entre alunos.
     */
    public static final int PORTA_BASE = Integer.parseInt(
            System.getenv().getOrDefault("PORTA_BASE", String.valueOf(4100 + OFFSET)));

    /**
     * Sprint 4: em containers as agencias se enxergam pelo nome do servico (agencia-0...), entao o
     * host de cada uma vem de {@code AGENCIAS_HOSTS}; fora de containers tudo e localhost.
     */
    private static final List<String> HOSTS = List.of(
            System.getenv().getOrDefault("AGENCIAS_HOSTS", "localhost,localhost,localhost").split(","));

    public static final List<Agencia> AGENCIAS = List.of(
            new Agencia(0, "http://" + HOSTS.get(0).trim() + ":" + PORTA_BASE),
            new Agencia(1, "http://" + HOSTS.get(1).trim() + ":" + (PORTA_BASE + 1)),
            new Agencia(2, "http://" + HOSTS.get(2).trim() + ":" + (PORTA_BASE + 2)));

    /**
     * Construtor privado: a classe so tem constantes e metodos estaticos, nao deve ser instanciada.
     */
    private ConfigAgencias() {
    }

    /**
     * Regra do particionamento: devolve qual agencia e dona da conta (idConta % 3). Ex.: conta 7 ->
     * agencia 1.
     */
    public static int agenciaResponsavel(int idConta) {
        return idConta % NUMERO_AGENCIAS;
    }

    /**
     * Devolve a URL base (http://localhost:porta) da agencia pedida. Lanca IllegalArgumentException
     * se o id nao existir.
     */
    public static String urlDaAgencia(int idAgencia) {
        return AGENCIAS.stream()
                .filter(agencia -> agencia.id() == idAgencia)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Agencia " + idAgencia + " nao configurada."))
                .url();
    }

    /**
     * Devolve a porta HTTP da agencia: PORTA_BASE (4145) + id. Agencia 0 = 4145, 1 = 4146, 2 =
     * 4147.
     */
    public static int portaDaAgencia(int idAgencia) {
        return PORTA_BASE + idAgencia;
    }

    public record Agencia(int id, String url) {
    }
}
