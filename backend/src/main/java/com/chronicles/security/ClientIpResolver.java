package com.chronicles.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;

/**
 * Ponto único de leitura do IP do cliente, usado por todos os rate limiters e logs de auditoria.
 *
 * <p>Retorna {@code getRemoteAddr()}. Com {@code server.forward-headers-strategy: framework}, o Spring já
 * substitui esse valor pelo {@code X-Forwarded-For}, o que só é seguro atrás de um proxy reverso que
 * <b>sobrescreve</b> o cabeçalho (decisions/info_alteration.md §5.4). Trocar a estratégia no
 * {@code application.yml} muda o comportamento em todos os pontos de uma vez.
 */
@Component
public class ClientIpResolver {

    public String resolve(HttpServletRequest request) {
        return request.getRemoteAddr();
    }
}
