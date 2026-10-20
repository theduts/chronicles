package com.chronicles.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.filter.CommonsRequestLoggingFilter;

@Configuration
public class WebConfig {

    /**
     * O corpo das requisições nunca vai para o log: ele carrega senhas (/auth/login, /auth/register),
     * o código de convite de campanha (/campaigns/join) e o e-mail do convidado (T-10-06). Uma lista de
     * rotas negadas não basta (o URI cru não é normalizado, ex.: /invites codificado em %XX), então o
     * payload fica desligado para todas as rotas.
     */
    @Bean
    public CommonsRequestLoggingFilter requestLoggingFilter() {
        CommonsRequestLoggingFilter filter = new CommonsRequestLoggingFilter();
        filter.setIncludeClientInfo(true);
        filter.setIncludeQueryString(true);
        filter.setIncludePayload(false);
        filter.setIncludeHeaders(false);
        filter.setAfterMessagePrefix("REQUEST DATA: ");
        return filter;
    }
}
