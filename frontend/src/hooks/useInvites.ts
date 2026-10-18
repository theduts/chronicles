import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { toast } from 'sonner';
import { api } from '../services/api';

export interface ReceivedInvite {
  id: string;
  campaignId: string;
  campaignName: string;
  dmName: string;
  createdAt: string;
  expiresAt: string;
}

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

/** Aceita um convite. Não altera a campanha selecionada (D-09). */
export function useAcceptInvite() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (invite: ReceivedInvite) => {
      await api.post(`/invites/${invite.id}/accept`);
      return invite;
    },
    onSuccess: (invite) => {
      toast.success(`Você entrou em ${invite.campaignName}`);
      queryClient.invalidateQueries({ queryKey: ['campaigns'] });
      queryClient.invalidateQueries({ queryKey: ['campaigns-for-character'] });
      queryClient.invalidateQueries({ queryKey: INVITES_KEY });
    },
    onError: (err: any) => {
      // 403/404/5xx já têm toast global no interceptor; aqui só 409/410 (convite indisponível ou expirado).
      const status = err?.response?.status;
      if (status === 409 || status === 410) {
        toast.error(err.response?.data?.detail || 'Não foi possível concluir a ação. Tente novamente.');
        queryClient.invalidateQueries({ queryKey: INVITES_KEY });
      }
    },
  });
}
