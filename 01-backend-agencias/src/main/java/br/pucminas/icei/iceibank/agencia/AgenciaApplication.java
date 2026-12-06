package br.pucminas.icei.iceibank.agencia;

import br.pucminas.icei.iceibank.agencia.config.ConfigAgencias;
import java.util.Map;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;

/**
 * Uma agencia do ICEIBank. O mesmo codigo e executado 3 vezes; a identidade de cada
 * execucao vem da variavel de ambiente {@code AGENCIA_ID}, que tambem determina a porta.
 */
@SpringBootApplication
public class AgenciaApplication {

    /**
     * Ponto de entrada da agencia. Le a variavel AGENCIA_ID (0, 1 ou 2), confere se ela existe em
     * ConfigAgencias e se TOKEN_INTERNO foi definido, calcula a porta (PORTA_BASE + id) e sobe o
     * Spring Boot. A recuperacao do 2PC (aborto presumido) roda durante a subida, ANTES de o
     * servidor aceitar requisicoes (Coordenador#recuperar e um @PostConstruct).
     */
    public static void main(String[] args) {
        int idAgencia = Integer.parseInt(System.getenv().getOrDefault("AGENCIA_ID", "0"));

        boolean configurada = ConfigAgencias.AGENCIAS.stream().anyMatch(a -> a.id() == idAgencia);
        if (!configurada) {
            System.err.println("Agencia " + idAgencia + " nao configurada em ConfigAgencias.");
            System.exit(1);
        }

        // Sprint 4: as rotas internas (Bully e 2PC) exigem um segredo compartilhado. Sem ele a
        // agencia nao conseguiria falar com as outras, entao nem sobe.
        String token = System.getenv("TOKEN_INTERNO");
        if (token == null || token.isBlank()) {
            System.err.println("Defina TOKEN_INTERNO (segredo compartilhado entre as agencias).");
            System.exit(1);
        }

        int porta = ConfigAgencias.portaDaAgencia(idAgencia);
        new SpringApplicationBuilder(AgenciaApplication.class)
                .properties(Map.of(
                        "iceibank.agencia.id", idAgencia,
                        "server.port", porta))
                .run(args);

        System.out.println("[Agencia " + idAgencia + "] ouvindo na porta " + porta);
    }
}
