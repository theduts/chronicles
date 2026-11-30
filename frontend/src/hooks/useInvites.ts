import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { toast } from 'sonner';
import { api } from '../services/api';
import { NOTIFICATIONS_KEY } from './useNotifications';

export interface ReceivedInvite {
  id: string;
  campaignId: string;
  campaignName: string;
  dmName: string;
  createdAt: string;
  expiresAt: string;
}

export type InviteActionTarget = {
  id: string;
  campaignName: string;
};

export const INVITES_KEY = ['invites'] as const;

/** Convites pendentes recebidos pelo usuário logado (nunca expõe e-mail do Mestre). */
export function useReceivedInvites(enabled = true) {
  return useQuery<ReceivedInvite[]>({
    queryKey: [...INVITES_KEY, 'received'],
    queryFn: async () => {
      const response = await api.get<ReceivedInvite[]>('/invites');
      return response.data;
    },
    enabled,
    // O QueryClient global desliga o refetch ao focar a janela; convites precisam dele (D-07).
    refetchOnWindowFocus: true,
  });
}

const EXPIRED_MESSAGE = 'Este convite expirou. Peça ao Mestre para convidar você de novo.';
const CAMPAIGN_FULL_MESSAGE = 'Campanha cheia. O convite continua pendente; tente de novo quando abrir uma vaga.';

/**
 * Erros de aceitar/recusar. 403/5xx já têm toast global no interceptor, e o 404 também:
 * aqui só se refaz a lista. 410 (expirado) e 409 (indisponível ou campanha cheia) ganham toast próprio.
 */
function handleInviteError(err: any, invalidate: () => void) {
  const status = err?.response?.status;
  const detail: string | undefined = err?.response?.data?.detail;
  const code: string | undefined = err?.response?.data?.code;
  if (status === 410) {
    toast.error(EXPIRED_MESSAGE);
    invalidate();
  } else if (status === 409) {
    // O servidor devolve um código estável no 409; o texto da mensagem pode mudar sem quebrar o comportamento.
    if (code === 'CAMPAIGN_FULL') {
      // O convite continua pendente: a linha permanece, sem refazer a lista.
      toast.error(CAMPAIGN_FULL_MESSAGE);
    } else {
      toast.error(detail || 'Não foi possível concluir a ação. Tente novamente.');
      invalidate();
    }
  } else if (status === 404) {
    invalidate();
  }
}

/** Aceita um convite. Não altera a campanha selecionada (D-09). */
export function useAcceptInvite() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (invite: InviteActionTarget) => {
      await api.post(`/invites/${invite.id}/accept`);
      return invite;
    },
    onSuccess: (invite) => {
      toast.success(`Você entrou em ${invite.campaignName}`);
      queryClient.invalidateQueries({ queryKey: ['campaigns'] });
      queryClient.invalidateQueries({ queryKey: ['campaigns-for-character'] });
      queryClient.invalidateQueries({ queryKey: INVITES_KEY });
      queryClient.invalidateQueries({ queryKey: NOTIFICATIONS_KEY });
    },
    onError: (err: any) =>
      handleInviteError(err, () => {
        queryClient.invalidateQueries({ queryKey: INVITES_KEY });
        queryClient.invalidateQueries({ queryKey: NOTIFICATIONS_KEY });
      }),
  });
}

/** Recusa um convite, sem confirmação (D-10). */
export function useDeclineInvite() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (invite: InviteActionTarget) => {
      await api.post(`/invites/${invite.id}/decline`);
      return invite;
    },
    onSuccess: () => {
      toast.info('Convite recusado');
      queryClient.invalidateQueries({ queryKey: INVITES_KEY });
      queryClient.invalidateQueries({ queryKey: NOTIFICATIONS_KEY });
    },
    onError: (err: any) =>
      handleInviteError(err, () => {
        queryClient.invalidateQueries({ queryKey: INVITES_KEY });
        queryClient.invalidateQueries({ queryKey: NOTIFICATIONS_KEY });
      }),
  });
}

