export const USERNAME_MIN_LENGTH = 3;
export const USERNAME_MAX_LENGTH = 30;

const ALLOWED_USERNAME_REGEX = /^[\p{L}\p{N}._ -]{3,30}$/u;

const RESERVED_USERNAMES = new Set([
  'admin',
  'administrador',
  'administrator',
  'suporte',
  'support',
  'sistema',
  'system',
  'mestre',
  'root',
  'moderador',
  'moderator',
  'chronicles',
  'oficial',
  'official',
  'staff',
]);

/**
 * Validação client-side espelhando UsernamePolicy.java (o backend continua sendo a fonte da verdade).
 */
export function validateUsername(raw: string): string | null {
  const trimmed = raw.trim();
  if (!trimmed) {
    return 'O nome de usuário é obrigatório.';
  }
  if (trimmed.includes('@')) {
    return "O nome de usuário não pode conter '@'.";
  }
  if (trimmed.length < USERNAME_MIN_LENGTH || trimmed.length > USERNAME_MAX_LENGTH) {
    return 'O nome de usuário deve ter entre 3 e 30 caracteres.';
  }
  if (!ALLOWED_USERNAME_REGEX.test(trimmed)) {
    return "Use apenas letras, números, espaços, '.', '_' ou '-' no nome de usuário.";
  }
  if (RESERVED_USERNAMES.has(trimmed.toLowerCase())) {
    return 'Este nome de usuário é reservado e não pode ser utilizado.';
  }
  return null;
}
