package com.chronicles.mail;

import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Instant;

/**
 * Envio dos e-mails de recuperação de senha. Nunca lança: uma falha do SMTP vira log (com o e-mail mascarado e
 * sem o link) e o usuário continua vendo a resposta neutra do pedido (decisions/recuperacao_senha.md).
 *
 * <p>Sem SMTP configurado a aplicação sobe normalmente e este serviço apenas registra que não enviou. Com
 * {@code chronicles.mail.log-links=true} (padrão fora de produção) o link vai para o log, para testar o fluxo.
 */
@Slf4j
@Service
public class EmailService {

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final String smtpHost;
    private final String smtpUser;
    private final String fromAddress;
    private final String fromName;
    private final boolean logLinks;

    public EmailService(
            ObjectProvider<JavaMailSender> mailSenderProvider,
            @Value("${spring.mail.host:}") String smtpHost,
            @Value("${spring.mail.username:}") String smtpUser,
            @Value("${chronicles.mail.from-address:}") String fromAddress,
            @Value("${chronicles.mail.from-name:Chronicles Support}") String fromName,
            @Value("${chronicles.mail.log-links:false}") boolean logLinks) {
        this.mailSenderProvider = mailSenderProvider;
        this.smtpHost = smtpHost;
        this.smtpUser = smtpUser;
        // No Gmail o remetente precisa ser a própria conta: sem MAIL_FROM_ADDRESS usa o usuário do SMTP
        this.fromAddress = StringUtils.hasText(fromAddress) ? fromAddress.trim() : smtpUser;
        this.fromName = fromName;
        this.logLinks = logLinks;
    }

    public boolean sendPasswordResetLink(String to, String username, String resetLink, int validityMinutes) {
        if (!isConfigured()) {
            log.warn("[PasswordReset] SMTP não configurado: e-mail de redefinição não enviado para {}", maskEmail(to));
            if (logLinks) {
                log.info("[PasswordReset] link de redefinição (apenas desenvolvimento) para {}: {}", maskEmail(to), resetLink);
            }
            return false;
        }
        return send(to, PasswordResetEmailTemplates.resetLink(username, resetLink, validityMinutes), "RESET_LINK");
    }

    public boolean sendPasswordChangedNotice(String to, String username, Instant changedAt) {
        if (!isConfigured()) {
            log.warn("[PasswordReset] SMTP não configurado: aviso de senha alterada não enviado para {}", maskEmail(to));
            return false;
        }
        return send(to, PasswordResetEmailTemplates.passwordChanged(username, changedAt), "PASSWORD_CHANGED");
    }

    boolean isConfigured() {
        return StringUtils.hasText(smtpHost)
                && StringUtils.hasText(smtpUser)
                && StringUtils.hasText(fromAddress)
                && mailSenderProvider.getIfAvailable() != null;
    }

    private boolean send(String to, PasswordResetEmailTemplates.Content content, String kind) {
        try {
            JavaMailSender sender = mailSenderProvider.getObject();
            MimeMessage message = sender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(new InternetAddress(fromAddress, fromName, "UTF-8"));
            helper.setTo(to);
            helper.setSubject(content.subject());
            helper.setText(content.text(), content.html());
            sender.send(message);
            log.info("[PasswordReset] e-mail {} enviado para {}", kind, maskEmail(to));
            return true;
        } catch (Exception ex) {
            // Só o tipo da falha vai para o log: a mensagem do provedor pode ecoar o conteúdo enviado
            log.error("[PasswordReset] falha ao enviar e-mail {} para {}: {}", kind, maskEmail(to), ex.getClass().getSimpleName());
            return false;
        }
    }

    static String maskEmail(String email) {
        if (email == null || email.isBlank()) {
            return "***";
        }
        int at = email.indexOf('@');
        if (at <= 0) {
            return "***";
        }
        return email.charAt(0) + "***" + email.substring(at);
    }
}
