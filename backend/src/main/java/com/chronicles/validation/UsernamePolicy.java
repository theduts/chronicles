package com.chronicles.validation;

import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Política compartilhada de validação de username para cadastro e alteração de conta.
 * Regras (decisions/info_alteration.md §2.2):
 * - 3 a 30 caracteres após trim();
 * - proibido conter '@';
 * - apenas letras Unicode, dígitos, ponto, sublinhado, espaço interno e hífen;
 * - proibidos nomes reservados (comparação case-insensitive).
 */
public final class UsernamePolicy {

    public static final int MIN_LENGTH = 3;
    public static final int MAX_LENGTH = 30;

    private static final Pattern ALLOWED_PATTERN = Pattern.compile("^[\\p{L}\\p{N}._ -]{3,30}$");

    private static final Set<String> RESERVED_NAMES = Set.of(
            "admin",
            "administrador",
            "administrator",
            "suporte",
            "support",
            "sistema",
            "system",
            "mestre",
            "root",
            "moderador",
            "moderator",
            "chronicles",
            "oficial",
            "official",
            "staff"
    );

    private UsernamePolicy() {
    }

    public static Optional<String> validate(String rawUsername) {
        if (rawUsername == null || rawUsername.isBlank()) {
            return Optional.of("O nome de usuário é obrigatório");
        }
        String trimmed = rawUsername.trim();
        if (trimmed.contains("@")) {
            return Optional.of("O nome de usuário não pode conter '@'");
        }
        if (trimmed.length() < MIN_LENGTH || trimmed.length() > MAX_LENGTH) {
            return Optional.of("O nome de usuário deve ter entre 3 e 30 caracteres");
        }
        if (!ALLOWED_PATTERN.matcher(trimmed).matches()) {
            return Optional.of("O nome de usuário contém caracteres inválidos. Use apenas letras, números, espaços, '.', '_' ou '-'");
        }
        if (RESERVED_NAMES.contains(trimmed.toLowerCase(Locale.ROOT))) {
            return Optional.of("Este nome de usuário é reservado e não pode ser utilizado");
        }
        return Optional.empty();
    }

    public static boolean isReserved(String username) {
        return username != null && RESERVED_NAMES.contains(username.trim().toLowerCase(Locale.ROOT));
    }
}
