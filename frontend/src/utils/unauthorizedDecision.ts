export type UnauthorizedAction = 'retry' | 'logout' | 'reject';

export interface UnauthorizedContext {
  /** Token enviado na requisição que voltou com 401 (null se ela saiu sem token). */
  sentToken: string | null;
  /** Token atual da store, lido depois de esperar uma troca de credencial em andamento. */
  currentToken: string | null;
  /** Usuário logado quando a requisição saiu. */
  sentUserId: string | null | undefined;
  /** Usuário logado agora. */
  currentUserId: string | null | undefined;
  /** A requisição já foi repetida uma vez com um token novo. */
  alreadyRetried: boolean;
}

/**
 * Decide o que fazer com um 401 fora de /auth/ (decisions/info_alteration.md §4.3):
 * - token mudou e é do mesmo usuário → repetir uma vez com o token novo;
 * - token mudou para outro usuário (ou já repetiu) → só rejeitar: a sessão atual é outra e continua válida;
 * - o token recusado é o atual → deslogar;
 * - requisição anônima (sem token) → só rejeitar, sem derrubar uma sessão criada depois que ela saiu.
 */
export function decideUnauthorized(ctx: UnauthorizedContext): UnauthorizedAction {
  const { sentToken, currentToken, sentUserId, currentUserId, alreadyRetried } = ctx;

  if (sentToken && currentToken && currentToken !== sentToken) {
    const sameUser = Boolean(currentUserId) && sentUserId === currentUserId;
    return sameUser && !alreadyRetried ? 'retry' : 'reject';
  }
  if (sentToken && sentToken === currentToken) {
    return 'logout';
  }
  return 'reject';
}
