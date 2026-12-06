import { api } from '../api';

/**
 * Pede o link de redefinição. A resposta é sempre a mesma (202), exista a conta ou não: a tela nunca deve
 * insinuar o contrário. Só o limite por IP responde 429 (o interceptor global mostra a contagem regressiva).
 */
export async function requestPasswordReset(identifier: string): Promise<string> {
  const response = await api.post<{ message: string }>('/auth/forgot-password', { identifier });
  return response.data.message;
}

/**
 * Envia a nova senha com o token do e-mail. 410 = link inválido, expirado, já usado ou substituído;
 * 400 = senha fora da política ou igual à atual (mensagem em `detail`).
 */
export async function confirmPasswordReset(token: string, newPassword: string): Promise<void> {
  await api.post('/auth/reset-password', { token, newPassword });
}
