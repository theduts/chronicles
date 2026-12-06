package com.chronicles.mail;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Textos dos e-mails de recuperação de senha, em HTML (layout de tabela e estilos inline, para funcionar nos
 * clientes de e-mail) e em texto puro. O aviso de "não responda" vem em destaque no topo, não no rodapé: a
 * caixa remetente não é monitorada e não tem resposta automática.
 */
public final class PasswordResetEmailTemplates {

    public static final String RESET_SUBJECT = "Redefinição de senha - Chronicles";
    public static final String CHANGED_SUBJECT = "Sua senha do Chronicles foi alterada";
    public static final String NO_REPLY_NOTICE =
            "Esta é uma mensagem automática. Não responda a este e-mail: esta caixa não é monitorada.";

    private static final DateTimeFormatter CHANGED_AT_FORMAT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy 'às' HH:mm", Locale.forLanguageTag("pt-BR"))
                    .withZone(ZoneId.of("America/Sao_Paulo"));

    private PasswordResetEmailTemplates() {
    }

    public record Content(String subject, String html, String text) {
    }

    public static Content resetLink(String username, String link, int validityMinutes) {
        String text = NO_REPLY_NOTICE + "\n\n"
                + "Olá, " + username + ".\n\n"
                + "Recebemos um pedido para redefinir a senha da sua conta no Chronicles. "
                + "Para escolher uma nova senha, abra o endereço abaixo. "
                + "O link vale por " + validityMinutes + " minutos e só pode ser usado uma vez.\n\n"
                + link + "\n\n"
                + "Se você não fez esse pedido, ignore este e-mail: sua senha continua a mesma e nada foi alterado.\n";

        String body = paragraph("Olá, <strong>" + esc(username) + "</strong>.")
                + paragraph("Recebemos um pedido para redefinir a senha da sua conta no Chronicles. "
                + "Para escolher uma nova senha, use o botão abaixo. O link vale por <strong>"
                + validityMinutes + " minutos</strong> e só pode ser usado uma vez.")
                + button(link, "Redefinir senha")
                + small("Se o botão não funcionar, copie e cole este endereço no navegador:<br>"
                + "<span style=\"word-break:break-all;color:#9e1b1b;\">" + esc(link) + "</span>")
                + paragraph("Se você não fez esse pedido, ignore este e-mail: sua senha continua a mesma e nada foi alterado.");

        return new Content(RESET_SUBJECT, page(body), text);
    }

    public static Content passwordChanged(String username, Instant changedAt) {
        String when = CHANGED_AT_FORMAT.format(changedAt) + " (horário de Brasília)";
        String text = NO_REPLY_NOTICE + "\n\n"
                + "Olá, " + username + ".\n\n"
                + "A senha da sua conta no Chronicles foi alterada em " + when + ". "
                + "Todos os dispositivos conectados foram desconectados.\n\n"
                + "Se foi você, não precisa fazer nada.\n\n"
                + "Se não foi você, redefina a senha agora mesmo pela opção \"Esqueci minha senha\" "
                + "na tela de login do Chronicles.\n";

        String body = paragraph("Olá, <strong>" + esc(username) + "</strong>.")
                + paragraph("A senha da sua conta no Chronicles foi alterada em <strong>" + esc(when)
                + "</strong>. Todos os dispositivos conectados foram desconectados.")
                + paragraph("Se foi você, não precisa fazer nada.")
                + paragraph("<strong>Se não foi você</strong>, redefina a senha agora mesmo pela opção "
                + "&quot;Esqueci minha senha&quot; na tela de login do Chronicles.");

        return new Content(CHANGED_SUBJECT, page(body), text);
    }

    private static String page(String body) {
        return "<!DOCTYPE html><html lang=\"pt-BR\"><head><meta charset=\"UTF-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\"></head>"
                + "<body style=\"margin:0;padding:0;background:#f3efe9;\">"
                + "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" "
                + "style=\"background:#f3efe9;padding:24px 12px;\"><tr><td align=\"center\">"
                + "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" "
                + "style=\"max-width:520px;background:#ffffff;border:1px solid #d9d2c7;\">"
                + "<tr><td style=\"background:#fff4d6;border-bottom:1px solid #e3cf8f;padding:12px 24px;"
                + "font:bold 13px/1.4 Arial,Helvetica,sans-serif;color:#5c4400;\">"
                + "&#9888; " + esc(NO_REPLY_NOTICE) + "</td></tr>"
                + "<tr><td style=\"padding:24px 24px 4px;font:bold 22px Georgia,serif;letter-spacing:3px;"
                + "color:#9e1b1b;text-transform:uppercase;\">Chronicles</td></tr>"
                + "<tr><td style=\"padding:8px 24px 24px;font:15px/1.6 Arial,Helvetica,sans-serif;color:#2b2622;\">"
                + body + "</td></tr>"
                + "</table></td></tr></table></body></html>";
    }

    private static String paragraph(String html) {
        return "<p style=\"margin:0 0 16px;\">" + html + "</p>";
    }

    private static String small(String html) {
        return "<p style=\"margin:0 0 16px;font-size:12px;color:#6b635b;\">" + html + "</p>";
    }

    private static String button(String href, String label) {
        return "<p style=\"margin:8px 0 20px;\"><a href=\"" + esc(href) + "\" "
                + "style=\"display:inline-block;background:#9e1b1b;color:#ffffff;text-decoration:none;"
                + "font:bold 13px Arial,Helvetica,sans-serif;letter-spacing:2px;text-transform:uppercase;"
                + "padding:14px 28px;\">" + esc(label) + "</a></p>";
    }

    /** Escapa só o que é sintaxe HTML. O documento é UTF-8, então os acentos seguem como estão. */
    private static String esc(String value) {
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
