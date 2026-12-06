/**
 * O link de redefinição de senha traz o token depois do '#': `/redefinir-senha#token=XXXX`. O fragmento nunca é
 * enviado ao servidor, nem aparece em logs de acesso ou no cabeçalho Referer (decisions/recuperacao_senha.md).
 */

export const RESET_PASSWORD_PATH = '/redefinir-senha';

/** Tokens do backend são base64url de 32 bytes (43 caracteres). O teto cobre variações sem aceitar lixo. */
const TOKEN_PATTERN = /^[A-Za-z0-9_-]{16,128}$/;

/** Lê o token do fragmento da URL. Devolve null se não houver token ou se o formato for inválido. */
export function readResetToken(hash: string): string | null {
  const fragment = hash.startsWith('#') ? hash.slice(1) : hash;
  const token = new URLSearchParams(fragment).get('token')?.trim() ?? '';
  return TOKEN_PATTERN.test(token) ? token : null;
}

/** Tira o token da barra de endereço (e do histórico) assim que ele foi lido. */
export function stripResetTokenFromUrl(): void {
  if (window.location.hash) {
    window.history.replaceState(window.history.state, '', window.location.pathname);
  }
}
