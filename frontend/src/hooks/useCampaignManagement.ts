import { useMutation, useQuery, useQueryClient, type QueryClient } from '@tanstack/react-query';
import { api } from '../services/api';
import { NOTIFICATIONS_KEY } from './useNotifications';
import { REVIEW_TICKETS_KEY } from './useReviewTickets';

export interface PendingInvite {
  id: string;
  inviteeUserId: string;
  inviteeName: string;
  inviteeEmail: string;
  createdAt: string;
  expiresAt: string;
}

export interface DetachPreviewItem {
  characterId: string;
  name: string;
  ownerId: string;
}

export const CAMPAIGN_INVITES_KEY = ['campaign-invites'] as const;

/** Depois de sair ou remover alguém, campanhas e personagens (vínculos) mudam. */
function invalidateMembership(queryClient: QueryClient) {
  queryClient.invalidateQueries({ queryKey: ['campaigns'] });
  queryClient.invalidateQueries({ queryKey: ['characters'] });
  queryClient.invalidateQueries({ queryKey: ['campaign-characters'] });
  queryClient.invalidateQueries({ queryKey: ['campaigns-for-character'] });
  queryClient.invalidateQueries({ queryKey: NOTIFICATIONS_KEY });
  queryClient.invalidateQueries({ queryKey: REVIEW_TICKETS_KEY });
}

/** Convites pendentes de uma campanha, visíveis ao Mestre. */
export function usePendingInvites(campaignId: string | null, enabled = true) {
  return useQuery<PendingInvite[]>({
    queryKey: [...CAMPAIGN_INVITES_KEY, campaignId],
    queryFn: async () => {
      const response = await api.get<PendingInvite[]>(`/campaigns/${campaignId}/invites`);
      return response.data;
    },
    enabled: enabled && !!campaignId,
  });
}

/** Envia convite por e-mail. O erro é tratado pela tela (skipGlobalErrorToast). */
export function useSendInvite() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({ campaignId, email }: { campaignId: string; email: string }) => {
      const response = await api.post(
        `/campaigns/${campaignId}/invites`,
        { email },
        { skipGlobalErrorToast: true },
      );
      return response.data;
    },
    onSuccess: (_data, { campaignId }) => {
      queryClient.invalidateQueries({ queryKey: ['campaigns'] });
      queryClient.invalidateQueries({ queryKey: [...CAMPAIGN_INVITES_KEY, campaignId] });
    },
  });
}

export function useCancelInvite() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({ campaignId, inviteId }: { campaignId: string; inviteId: string }) => {
      await api.delete(`/campaigns/${campaignId}/invites/${inviteId}`);
    },
    // onSettled: se o cancelamento falhar (409 já respondido, 404), a lista precisa recarregar,
    // senão a linha continua na tela com o botão ativo e toda nova tentativa falha igual (WR-09).
    onSettled: (_data, _error, { campaignId }) => {
      queryClient.invalidateQueries({ queryKey: [...CAMPAIGN_INVITES_KEY, campaignId] });
    },
  });
}

/** Mestre remove um jogador; os personagens dele ficam sem campanha. */
export function useRemovePlayer() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({ campaignId, userId }: { campaignId: string; userId: string }) => {
      await api.delete(`/campaigns/${campaignId}/players/${userId}`);
    },
    onSuccess: () => invalidateMembership(queryClient),
  });
}

/** O próprio jogador sai da campanha. */
export function useLeaveCampaign() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({ campaignId }: { campaignId: string }) => {
      await api.delete(`/campaigns/${campaignId}/players/me`);
    },
    onSuccess: () => invalidateMembership(queryClient),
  });
}

export function useRegenerateInviteCode() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({ campaignId }: { campaignId: string }) => {
      const response = await api.post(`/campaigns/${campaignId}/invite-code/regenerate`);
      return response.data;
    },
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['campaigns'] });
    },
  });
}

/**
 * Personagens que ficarão sem campanha. Com userId: só os daquele jogador;
 * sem userId: de todos os jogadores da campanha (exclusão da campanha).
 */
export function useDetachPreview(
  campaignId: string | null,
  userId: string | undefined,
  enabled: boolean,
) {
  return useQuery<DetachPreviewItem[]>({
    queryKey: ['detach-preview', campaignId, userId ?? 'all'],
    queryFn: async () => {
      const response = await api.get<DetachPreviewItem[]>(`/campaigns/${campaignId}/detach-preview`, {
        params: userId ? { userId } : undefined,
      });
      return response.data;
    },
    enabled: enabled && !!campaignId,
    staleTime: 0,
    gcTime: 0,
  });
}
