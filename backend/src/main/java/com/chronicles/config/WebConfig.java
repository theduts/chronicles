package com.chronicles.config;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.filter.CommonsRequestLoggingFilter;

import java.util.regex.Pattern;

@Configuration
public class WebConfig {

    /** Rota de convite: o payload carrega o e-mail do convidado e não pode ir para o log (T-10-06). */
    private static final Pattern INVITE_URI = Pattern.compile("^/api/campaigns/[^/]+/invites/?$");

    @Bean
    public CommonsRequestLoggingFilter requestLoggingFilter() {
        CommonsRequestLoggingFilter filter = new CommonsRequestLoggingFilter() {
            @Override
            protected boolean shouldLog(HttpServletRequest request) {
                return super.shouldLog(request) && !INVITE_URI.matcher(request.getRequestURI()).matches();
            }
        };
        filter.setIncludeClientInfo(true);
        filter.setIncludeQueryString(true);
        filter.setIncludePayload(true);
        filter.setMaxPayloadLength(1000);
        filter.setIncludeHeaders(false);
        filter.setAfterMessagePrefix("REQUEST DATA: ");
        return filter;
    }
}
