package br.pucminas.icei.iceibank.agencia;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.pucminas.icei.iceibank.agencia.DoisPCDeTeste.RedeEmMemoria;
import br.pucminas.icei.iceibank.agencia.doispc.TransporteDoisPC.RespostaEncaminhada;
import br.pucminas.icei.iceibank.agencia.model.Conta;
import br.pucminas.icei.iceibank.agencia.model.EstadoAgencia;
import br.pucminas.icei.iceibank.agencia.security.JwtService;
import br.pucminas.icei.iceibank.agencia.service.BullyService;
import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Sprint 4: toda transferencia passa pelo 2PC coordenado pela lider. Aqui a Agencia 0 (o contexto
 * Spring) e a lider na maior parte dos testes; a Agencia 1 e simulada em memoria.
 */
@SpringBootTest(properties = {
        "iceibank.agencia.id=0",
        "iceibank.dados.pasta=target/test-data/transferencias",
        "iceibank.mensageria.habilitada=false",
        "iceibank.bully.habilitado=false",
        "iceibank.2pc.tarefas-habilitadas=false",
        "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.amqp.RabbitAutoConfiguration"
})
@Import({MensageriaDeTeste.class, DoisPCDeTeste.class})
@AutoConfigureMockMvc
class TransferenciasControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private EstadoAgencia estado;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private BullyService bully;

    @Autowired
    private RedeEmMemoria rede;

    private EstadoAgencia agencia1;

    @BeforeEach
    void prepararContas() {
        synchronized (estado) {
            estado.contas().clear();
            estado.coordenacoes().clear();
            estado.participacoes().clear();
            // 0 e 3 pertencem a Agencia 0 (0 % 3 == 0 e 3 % 3 == 0); 1 pertence a Agencia 1.
            estado.contas().put(0, new Conta(0, "Ana", new BigDecimal("100")));
            estado.contas().put(3, new Conta(3, "Carla", new BigDecimal("10")));
            estado.salvar();
        }
        agencia1 = rede.reiniciarAgencia1("target/test-data/transferencias/agencia-1-" + System.nanoTime());
        agencia1.contas().put(1, new Conta(1, "Bruno", new BigDecimal("0")));
        bully.receberCoordenador(0, new int[] {0, 0, 0});
    }

    private ResultActions transferir(String corpo) throws Exception {
        return mockMvc.perform(post("/transferencias").contentType(MediaType.APPLICATION_JSON)
                .with(TokenDeTeste.deUsuario(jwtService))
                .content(corpo));
    }

    private BigDecimal saldo(int conta) {
        return estado.contas().get(conta).getSaldo();
    }

    @Test
    @DisplayName("transferencia na mesma agencia passa pelo 2PC: COMMIT e saldos movidos")
    void transferenciaLocal() throws Exception {
        transferir("{\"idOrigem\":0,\"idDestino\":3,\"valor\":30}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resultado").value("COMMIT"))
                .andExpect(jsonPath("$.txId").exists())
                .andExpect(jsonPath("$.mensagem").exists());

        assertEquals(0, new BigDecimal("70").compareTo(saldo(0)));
        assertEquals(0, new BigDecimal("40").compareTo(saldo(3)));
    }

    @Test
    @DisplayName("transferencia entre agencias: debito na 0 e credito na 1, os dois aplicados")
    void transferenciaEntreAgencias() throws Exception {
        transferir("{\"idOrigem\":0,\"idDestino\":1,\"valor\":30}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resultado").value("COMMIT"));

        assertEquals(0, new BigDecimal("70").compareTo(saldo(0)));
        assertEquals(0, new BigDecimal("30").compareTo(agencia1.contas().get(1).getSaldo()));
    }

    @Test
    @DisplayName("saldo insuficiente: 422 com o motivo e nenhum efeito residual")
    void transferenciaSemSaldo() throws Exception {
        transferir("{\"idOrigem\":0,\"idDestino\":3,\"valor\":500}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.resultado").value("ABORT"))
                .andExpect(jsonPath("$.motivos[0]").value("Saldo insuficiente."))
                .andExpect(jsonPath("$.erro").exists());

        assertEquals(0, new BigDecimal("100").compareTo(saldo(0)));
        assertEquals(0, BigDecimal.ZERO.compareTo(estado.contas().get(0).getReservado()));
    }

    @Test
    @DisplayName("destino inexistente: 422 e o debito NAO acontece (no Sprint 2 o dinheiro sumia)")
    void transferenciaParaContaInexistente() throws Exception {
        transferir("{\"idOrigem\":0,\"idDestino\":99,\"valor\":30}")
                .andExpect(status().isUnprocessableEntity());

        assertEquals(0, new BigDecimal("100").compareTo(saldo(0)));
    }

    @Test
    @DisplayName("agencia de destino fora do ar: voto NAO por timeout, 422 e saldo intacto")
    void participanteForaDoAr() throws Exception {
        transferir("{\"idOrigem\":0,\"idDestino\":2,\"valor\":30}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.resultado").value("ABORT"));

        assertEquals(0, new BigDecimal("100").compareTo(saldo(0)));
    }

    @Test
    @DisplayName("agencia que nao e a lider encaminha para a lider e devolve a resposta dela")
    void encaminhaParaALider() throws Exception {
        bully.receberCoordenador(2, new int[] {0, 0, 1});
        rede.liderRemotaResponde(new RespostaEncaminhada(200, Map.of("resultado", "COMMIT", "coordenador", 2)));

        transferir("{\"idOrigem\":0,\"idDestino\":1,\"valor\":30}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.coordenador").value(2));

        assertEquals(1, rede.encaminhadas().size());
        assertEquals(0, new BigDecimal("100").compareTo(saldo(0)), "quem aplica e a lider, nao esta agencia");
    }

    @Test
    @DisplayName("lider inacessivel: 503 avisando que o resultado e incerto")
    void liderInacessivel() throws Exception {
        bully.receberCoordenador(2, new int[] {0, 0, 1});
        rede.liderRemotaResponde(null);

        transferir("{\"idOrigem\":0,\"idDestino\":1,\"valor\":30}")
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.erro").exists());
    }

    @Test
    @DisplayName("dados invalidos continuam recusados com 400")
    void dadosInvalidos() throws Exception {
        transferir("{\"idOrigem\":0,\"idDestino\":0,\"valor\":30}").andExpect(status().isBadRequest());
        transferir("{\"idOrigem\":0,\"idDestino\":3,\"valor\":0}").andExpect(status().isBadRequest());
    }
}
