package com.chronicles.mail;

import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EmailServiceTest {

    private static final String LINK = "http://localhost:4000/redefinir-senha#token=abc123TOKEN";

    private final JavaMailSender sender = mock(JavaMailSender.class);

    @SuppressWarnings("unchecked")
    private EmailService service(String host, String user, String from, boolean logLinks) {
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(sender);
        when(provider.getObject()).thenReturn(sender);
        return new EmailService(provider, host, user, from, "Chronicles Support", logLinks);
    }

    private MimeMessage newMessage() {
        return new MimeMessage(Session.getInstance(new Properties()));
    }

    @Test
    @DisplayName("Envia com o remetente configurado, aviso de no-reply e o link em HTML e texto")
    void sendsResetEmailWithNoReplyNoticeAndLink() throws Exception {
        when(sender.createMimeMessage()).thenReturn(newMessage());
        EmailService service = service("smtp.gmail.com", "chronicles.rpg.app@gmail.com", "chronicles.rpg.app@gmail.com", false);

        boolean sent = service.sendPasswordResetLink("jogador@exemplo.com", "Aragorn", LINK, 30);

        assertThat(sent).isTrue();
        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(sender).send(captor.capture());
        MimeMessage message = captor.getValue();
        message.saveChanges();
        InternetAddress from = (InternetAddress) message.getFrom()[0];
        assertThat(from.getAddress()).isEqualTo("chronicles.rpg.app@gmail.com");
        assertThat(from.getPersonal()).isEqualTo("Chronicles Support");
        assertThat(message.getAllRecipients()[0].toString()).isEqualTo("jogador@exemplo.com");
        assertThat(message.getSubject()).isEqualTo(PasswordResetEmailTemplates.RESET_SUBJECT);

        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        message.writeTo(raw);
        String mime = raw.toString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(mime).contains("text/plain").contains("text/html");
    }

    @Test
    @DisplayName("Sem MAIL_FROM_ADDRESS o remetente é o usuário do SMTP")
    void fallsBackToSmtpUserAsSender() throws Exception {
        when(sender.createMimeMessage()).thenReturn(newMessage());
        EmailService service = service("smtp.gmail.com", "conta@gmail.com", "", false);

        service.sendPasswordChangedNotice("jogador@exemplo.com", "Aragorn", Instant.parse("2026-12-06T15:30:00Z"));

        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(sender).send(captor.capture());
        assertThat(((InternetAddress) captor.getValue().getFrom()[0]).getAddress()).isEqualTo("conta@gmail.com");
    }

    @Test
    @DisplayName("Sem SMTP configurado não envia e devolve false")
    void doesNotSendWhenSmtpIsNotConfigured() {
        EmailService service = service("", "", "", false);

        assertThat(service.sendPasswordResetLink("jogador@exemplo.com", "Aragorn", LINK, 30)).isFalse();
        assertThat(service.sendPasswordChangedNotice("jogador@exemplo.com", "Aragorn", Instant.now())).isFalse();
        verify(sender, never()).send(any(MimeMessage.class));
    }

    @Test
    @DisplayName("Falha do SMTP nunca lança: devolve false")
    void smtpFailureNeverThrows() {
        when(sender.createMimeMessage()).thenReturn(newMessage());
        doThrow(new MailSendException("535 credenciais recusadas")).when(sender).send(any(MimeMessage.class));
        EmailService service = service("smtp.gmail.com", "conta@gmail.com", "conta@gmail.com", false);

        assertThat(service.sendPasswordResetLink("jogador@exemplo.com", "Aragorn", LINK, 30)).isFalse();
    }

    @Test
    @DisplayName("Os modelos trazem o aviso de no-reply em destaque, escapam o nome e incluem o link")
    void templatesCarryNoReplyNoticeAndEscapeUserData() {
        PasswordResetEmailTemplates.Content reset =
                PasswordResetEmailTemplates.resetLink("<script>alert(1)</script>", LINK, 30);

        assertThat(reset.html()).contains(PasswordResetEmailTemplates.NO_REPLY_NOTICE)
                .contains("&lt;script&gt;alert(1)&lt;/script&gt;")
                .doesNotContain("<script>")
                .contains(LINK)
                .contains("30 minutos");
        assertThat(reset.text()).startsWith(PasswordResetEmailTemplates.NO_REPLY_NOTICE).contains(LINK);
        // O aviso vem antes de qualquer outro conteúdo, não no rodapé
        assertThat(reset.html().indexOf(PasswordResetEmailTemplates.NO_REPLY_NOTICE))
                .isLessThan(reset.html().indexOf("Redefinir senha"));

        PasswordResetEmailTemplates.Content changed =
                PasswordResetEmailTemplates.passwordChanged("Aragorn", Instant.parse("2026-12-06T15:30:00Z"));
        assertThat(changed.text()).startsWith(PasswordResetEmailTemplates.NO_REPLY_NOTICE)
                .contains("06/12/2026 às 12:30 (horário de Brasília)")
                .contains("Esqueci minha senha");
        assertThat(changed.html()).contains(PasswordResetEmailTemplates.NO_REPLY_NOTICE);
    }

    @Test
    @DisplayName("E-mail mascarado nos logs")
    void masksEmailForLogs() {
        assertThat(EmailService.maskEmail("jogador@exemplo.com")).isEqualTo("j***@exemplo.com");
        assertThat(EmailService.maskEmail("sem-arroba")).isEqualTo("***");
        assertThat(EmailService.maskEmail(null)).isEqualTo("***");
    }
}
