/**
 * Verifica se um usuário possui privilégios de administrador no frontend.
 * No Chronicles, o AuthView mapeia ROLE_ADMIN para 'dm' e ROLE_USER para 'player'.
 * Para compatibilidade com os dois formatos, tratamos tanto 'ROLE_ADMIN' quanto 'dm' como administradores.
 */
export function isAdminUser(user: { role?: string } | null | undefined): boolean {
  if (!user || !user.role) {
    return false;
  }
  return user.role === 'ROLE_ADMIN' || user.role === 'dm';
}
