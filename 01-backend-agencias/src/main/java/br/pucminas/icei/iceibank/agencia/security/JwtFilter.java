package br.pucminas.icei.iceibank.agencia.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Exige um JWT valido em todas as rotas que leem ou modificam contas.
 *
 * <p>Rotas publicas: {@code /auth/login} (onde o token e obtido) e o preflight CORS.
 *
 * <p>No Sprint 2 a rota interna {@code creditar-remoto} deixou de existir: o credito entre
 * agencias chega pelo RabbitMQ, que nao passa por este filtro (ver 04-documentacao/RESPOSTAS.md, Parte C).
 *
 * <p>No Sprint 3 as rotas {@code /bully/**} tambem ficam publicas: eleicao e coordenador sao
 * trocadas entre agencias, que nao tem login de usuario, e o app mobile consulta
 * {@code GET /bully/lider} antes de qualquer login. O preco e que qualquer um na rede pode
 * forjar uma mensagem de coordenador e se anunciar lider (discutido na pergunta 5.5).
 *
 * <p>No Sprint 4 as rotas internas ({@code /2pc/**}, eleicao e coordenador do Bully) passam a ser
 * protegidas por outro filtro, o {@link TokenInternoFilter} (segredo compartilhado entre agencias),
 * e {@code GET /saude} fica publico para o healthcheck do Docker.
 */
@Component
public class JwtFilter extends OncePerRequestFilter {

    public static final String ATRIBUTO_USUARIO = "usuarioAutenticado";

    private final JwtService jwtService;

    /** Recebe por injecao o JwtService, usado para validar o token. */
    public JwtFilter(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    /**
     * Executado em TODA requisicao. Libera as rotas publicas; nas demais exige o cabecalho
     * Authorization: Bearer, valida assinatura e expiracao do token e confere se o tipo e USUARIO.
     * Em qualquer falha responde 401 com a explicacao e interrompe a requisicao.
     */
    @Override
    protected void doFilterInternal(HttpServletRequest requisicao, HttpServletResponse resposta,
            FilterChain cadeia) throws ServletException, IOException {

        if (rotaPublica(requisicao)) {
            cadeia.doFilter(requisicao, resposta);
            return;
        }

        String cabecalho = requisicao.getHeader(HttpHeaders.AUTHORIZATION);
        if (cabecalho == null || !cabecalho.startsWith("Bearer ")) {
            recusar(resposta, "Token ausente. Envie o cabecalho Authorization: Bearer <token>.");
            return;
        }

        Claims claims;
        try {
            claims = jwtService.validar(cabecalho.substring("Bearer ".length()).trim());
        } catch (ExpiredJwtException expirado) {
            recusar(resposta, "Token expirado. Faca login novamente.");
            return;
        } catch (JwtException | IllegalArgumentException invalido) {
            recusar(resposta, "Token invalido.");
            return;
        }

        String tipoDoToken = String.valueOf(claims.get(JwtService.CLAIM_TIPO));
        if (!JwtService.TIPO_USUARIO.equals(tipoDoToken)) {
            recusar(resposta, "Token do tipo " + tipoDoToken + " nao autorizado nesta rota.");
            return;
        }

        requisicao.setAttribute(ATRIBUTO_USUARIO, claims.getSubject());
        cadeia.doFilter(requisicao, resposta);
    }

    /**
     * Diz se a rota dispensa JWT: preflight CORS (OPTIONS), /auth/*, /bully/*, /2pc/* (protegidas
     * pelo token interno), /saude e /error.
     */
    private boolean rotaPublica(HttpServletRequest requisicao) {
        String caminho = requisicao.getRequestURI();
        return HttpMethod.OPTIONS.matches(requisicao.getMethod())
                || caminho.startsWith("/auth/")
                || caminho.startsWith("/bully/")
                || caminho.startsWith("/2pc/")
                || caminho.equals("/saude")
                || caminho.equals("/error");
    }

    /** Escreve a resposta 401 com um JSON {"erro": mensagem}. */
    private void recusar(HttpServletResponse resposta, String mensagem) throws IOException {
        resposta.setStatus(HttpStatus.UNAUTHORIZED.value());
        resposta.setContentType(MediaType.APPLICATION_JSON_VALUE);
        resposta.setCharacterEncoding("UTF-8");
        resposta.getWriter().write("{\"erro\":\"" + mensagem + "\"}");
    }
}
