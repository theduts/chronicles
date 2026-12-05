import { useMutation } from '@tanstack/react-query';
import { toast } from 'sonner';
import { api, trackCredentialChange } from '../services/api';
import { getRetryAfterSeconds } from './useApiErrorToast';
import { useAppStore } from '../store/useAppStore';

export interface AuthResponseDto {
  token: string;
  type: string;
  id: string;
  username: string;
  email: string;
  role: string;
  lastViewMode?: string | null;
  lastCampaignDmSession?: string | null;
  lastCampaignPlayerSession?: string | null;
  usernameRenamed?: boolean;
}

export interface UserSessionResponseDto {
  id: string;
  username: string;
  email: string;
  role: string;
  lastViewMode?: string | null;
  lastCampaignDmSession?: string | null;
  lastCampaignPlayerSession?: string | null;
}

/** Tempo de espera legível para a mensagem de bloqueio da modal ("45 s", "5 min"). */
export function formatWaitTime(totalSeconds: number): string {
  const seconds = Math.max(1, Math.ceil(totalSeconds));
  if (seconds < 60) {
    return `${seconds} s`;
  }
  return `${Math.ceil(seconds / 60)} min`;
}

export function extractAccountErrorMessage(error: any, fallback: string): string {
  if (error?.response?.status === 429) {
    // As modais usam skipGlobalErrorToast, então o tempo do Retry-After precisa aparecer aqui
    const detail = error?.response?.data?.detail || 'Muitas tentativas.';
    return `${detail} Tente novamente em ${formatWaitTime(getRetryAfterSeconds(error))}.`;
  }
  const fieldErrors = error?.response?.data?.errors;
  if (fieldErrors && typeof fieldErrors === 'object') {
    const first = Object.values(fieldErrors)[0];
    if (typeof first === 'string' && first.trim()) {
      return first;
    }
  }
  return (
    error?.response?.data?.detail ||
    error?.response?.data?.message ||
    fallback
  );
}

/**
 * Grava o token novo devolvido pelo servidor sem sair da tela atual (ver replaceSession na store).
 * Roda dentro da própria chamada, antes de a promessa resolver: assim, um 401 de outra requisição que esperou
 * em trackCredentialChange já encontra o token novo na store e repete a requisição em vez de deslogar.
 */
function applyAuthResponse(data: AuthResponseDto) {
  useAppStore.getState().replaceSession(data.token, {
    id: String(data.id),
    username: data.username,
    name: data.username,
    email: data.email,
    role: data.role,
  });
}

/** Chamada que troca credenciais e revoga os tokens anteriores; o token novo é gravado antes de resolver. */
function changeCredentials(url: string, payload: unknown, method: 'patch' | 'post'): Promise<AuthResponseDto> {
  return trackCredentialChange(
    api[method]<AuthResponseDto>(url, payload, { skipGlobalErrorToast: true, credentialChange: true }).then((response) => {
      applyAuthResponse(response.data);
      return response.data;
    })
  );
}

// Sem atualização otimista: nada a desfazer no onError (regra 18). Os erros são mostrados pelas modais.

export function useChangeUsernameMutation() {
  return useMutation({
    mutationFn: async (payload: { username: string }) => {
      const response = await api.patch<UserSessionResponseDto>(
        '/users/me/username',
        payload,
        { skipGlobalErrorToast: true }
      );
      return response.data;
    },
    onSuccess: (data) => {
      useAppStore.getState().syncSession({
        username: data.username,
        email: data.email,
        role: data.role,
        lastViewMode: data.lastViewMode,
        lastCampaignDmSession: data.lastCampaignDmSession,
        lastCampaignPlayerSession: data.lastCampaignPlayerSession,
      });
      toast.success('Nome de usuário atualizado com sucesso.');
    },
  });
}

export function useChangeEmailMutation() {
  return useMutation({
    mutationFn: (payload: { currentPassword: string; newEmail: string }) =>
      changeCredentials('/users/me/email', payload, 'patch'),
    onSuccess: () => {
      toast.success('E-mail atualizado. Outras sessões foram encerradas.');
    },
  });
}

export function useChangePasswordMutation() {
  return useMutation({
    mutationFn: (payload: { currentPassword: string; newPassword: string }) =>
      changeCredentials('/users/me/password', payload, 'patch'),
    onSuccess: () => {
      toast.success('Senha atualizada. Outras sessões foram encerradas.');
    },
  });
}

export function useRevokeAllSessionsMutation() {
  return useMutation({
    mutationFn: (payload: { currentPassword: string }) =>
      changeCredentials('/users/me/sessions/revoke-all', payload, 'post'),
    onSuccess: () => {
      toast.success('Todas as outras sessões foram encerradas.');
    },
  });
}
