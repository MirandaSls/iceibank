package br.pucminas.icei.iceibank.agencia.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Protege as rotas que so outras agencias deveriam chamar (Bully e 2PC) com um segredo
 * compartilhado no cabecalho {@code x-token-interno} (Sprint 4, Parte A).
 *
 * <p>{@code GET /bully/lider} continua publico: o app Flutter e o heartbeat usam. Sem token
 * configurado, TODAS as rotas internas sao recusadas (seguro por padrao).
 */
@Component
public class TokenInternoFilter extends OncePerRequestFilter {

    public static final String CABECALHO = "x-token-interno";

    private final byte[] tokenEsperado;

    /** Le o segredo de TOKEN_INTERNO (o mesmo nas 3 agencias). */
    public TokenInternoFilter(@Value("${iceibank.token-interno:}") String token) {
        this.tokenEsperado = token == null ? new byte[0] : token.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest requisicao, HttpServletResponse resposta,
            FilterChain cadeia) throws ServletException, IOException {
        if (!rotaInterna(requisicao) || tokenValido(requisicao.getHeader(CABECALHO))) {
            cadeia.doFilter(requisicao, resposta);
            return;
        }
        resposta.setStatus(HttpStatus.UNAUTHORIZED.value());
        resposta.setContentType(MediaType.APPLICATION_JSON_VALUE);
        resposta.setCharacterEncoding("UTF-8");
        resposta.getWriter().write("{\"erro\":\"Token interno ausente ou invalido.\"}");
    }

    /** Rotas internas: tudo em /2pc/ e as mensagens do Bully (eleicao e coordenador). */
    static boolean rotaInterna(HttpServletRequest requisicao) {
        if (HttpMethod.OPTIONS.matches(requisicao.getMethod())) {
            return false;
        }
        String caminho = requisicao.getRequestURI();
        return caminho.startsWith("/2pc/")
                || caminho.equals("/bully/eleicao")
                || caminho.equals("/bully/coordenador");
    }

    /** Comparacao em tempo constante: nao vaza, pelo tempo de resposta, quantos bytes acertaram. */
    private boolean tokenValido(String recebido) {
        if (tokenEsperado.length == 0 || recebido == null) {
            return false;
        }
        return MessageDigest.isEqual(tokenEsperado, recebido.getBytes(StandardCharsets.UTF_8));
    }
}
