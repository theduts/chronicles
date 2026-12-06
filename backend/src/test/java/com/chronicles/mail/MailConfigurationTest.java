package com.chronicles.mail;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Trava a parte da configuração de SMTP que um erro de digitação no {@code application.yml} desligaria sem
 * ninguém perceber: STARTTLS obrigatório (a senha de app nunca trafega em texto puro) e os timeouts, que
 * impedem uma conexão travada de segurar a thread de envio.
 */
@SpringBootTest
class MailConfigurationTest {

    @Autowired
    private JavaMailSenderImpl mailSender;

    @Test
    @DisplayName("SMTP exige STARTTLS e autenticação, com timeouts e UTF-8")
    void smtpRequiresStartTlsAndHasTimeouts() {
        Properties props = mailSender.getJavaMailProperties();

        assertThat(props.getProperty("mail.smtp.auth")).isEqualTo("true");
        assertThat(props.getProperty("mail.smtp.starttls.enable")).isEqualTo("true");
        assertThat(props.getProperty("mail.smtp.starttls.required")).isEqualTo("true");
        assertThat(props.getProperty("mail.smtp.connectiontimeout")).isEqualTo("5000");
        assertThat(props.getProperty("mail.smtp.timeout")).isEqualTo("10000");
        assertThat(props.getProperty("mail.smtp.writetimeout")).isEqualTo("10000");
        assertThat(mailSender.getPort()).isEqualTo(587);
        assertThat(mailSender.getDefaultEncoding()).isEqualTo("UTF-8");
    }
}
