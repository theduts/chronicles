package com.chronicles.validation;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Política única de senha para cadastro e troca de senha (decisions/info_alteration.md §6).
 * - Mínimo 8 caracteres (NIST SP 800-63B);
 * - Máximo 72 bytes em UTF-8 (limite real do bcrypt);
 * - Bloqueio contra lista das 10 mil senhas mais comuns (case-insensitive);
 * - Proibido ser igual ao e-mail, à parte local do e-mail ou ao username (case-insensitive).
 */
@Component
public class PasswordPolicyValidator {

    public static final int MIN_LENGTH = 8;
    public static final int MAX_UTF8_BYTES = 72;
    private static final String COMMON_PASSWORDS_RESOURCE = "security/common-passwords.txt";

    private final Set<String> commonPasswords;

    public PasswordPolicyValidator() {
        this.commonPasswords = loadCommonPasswords();
    }

    public Optional<String> validate(String password, String email, String username) {
        if (password == null || password.isEmpty()) {
            return Optional.of("A senha é obrigatória.");
        }
        if (password.length() < MIN_LENGTH) {
            return Optional.of("A senha deve ter no mínimo 8 caracteres.");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_UTF8_BYTES) {
            return Optional.of("A senha não pode exceder 72 bytes.");
        }

        String normalized = password.toLowerCase(Locale.ROOT);
        if (commonPasswords.contains(normalized)) {
            return Optional.of("Esta senha é muito comum. Escolha uma senha mais segura.");
        }
        if (matchesIdentity(normalized, email, username)) {
            return Optional.of("A senha não pode ser igual ao seu e-mail ou nome de usuário.");
        }
        return Optional.empty();
    }

    public void assertValid(String password, String email, String username) {
        validate(password, email, username).ifPresent(message -> {
            throw new IllegalArgumentException(message);
        });
    }

    public boolean isCommonPassword(String password) {
        return password != null && commonPasswords.contains(password.toLowerCase(Locale.ROOT));
    }

    private static boolean matchesIdentity(String normalizedPassword, String email, String username) {
        if (email != null && !email.isBlank()) {
            String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
            if (normalizedPassword.equals(normalizedEmail)) {
                return true;
            }
            int atIndex = normalizedEmail.indexOf('@');
            if (atIndex > 0) {
                String localPart = normalizedEmail.substring(0, atIndex);
                if (normalizedPassword.equals(localPart)) {
                    return true;
                }
            }
        }
        if (username != null && !username.isBlank()) {
            String normalizedUsername = username.trim().toLowerCase(Locale.ROOT);
            if (normalizedPassword.equals(normalizedUsername)) {
                return true;
            }
        }
        return false;
    }

    private static Set<String> loadCommonPasswords() {
        ClassPathResource resource = new ClassPathResource(COMMON_PASSWORDS_RESOURCE);
        Set<String> set = new HashSet<>(16384);
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(resource.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String trimmed = line.trim();
                if (!trimmed.isEmpty() && !trimmed.startsWith("#")) {
                    set.add(trimmed.toLowerCase(Locale.ROOT));
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("Falha ao carregar lista de senhas comuns: " + COMMON_PASSWORDS_RESOURCE, e);
        }
        return Collections.unmodifiableSet(set);
    }
}
