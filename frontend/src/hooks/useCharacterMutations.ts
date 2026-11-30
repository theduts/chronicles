import { useState } from 'react';
import axios from 'axios';
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { Character, User } from '../types';
import { api } from '../services/api';
import * as errorUtils from './useApiErrorToast';
import { toast } from 'sonner';
import { REVIEW_TICKETS_KEY } from './useReviewTickets';
import { NOTIFICATIONS_KEY } from './useNotifications';
import { queryClient as globalQueryClient } from '../queryClient';

export function useCharacterMutations(
  user: User | null,
  token: string | null,
  activeCampaignId: string,
  userRole: 'player' | 'dm' = 'player'
) {
  const queryClient = useQueryClient();
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const clearFieldErrors = () => setFieldErrors({});

  const { data: characters = [], isLoading: isLoadingCharacters, refetch: refetchCharacters } = useQuery<Character[]>({
    queryKey: ['characters', userRole],
    queryFn: async () => {
      const response = await api.get<Character[]>('/characters', {
        params: { role: userRole }
      });
      return response.data;
    },
    enabled: !!token && !!user,
  });

  const createCharacterMutation = useMutation({
    mutationFn: async (newChar: Character) => {
      const { portraitKey, portraitUrl: _pu, ...rest } = newChar as any;
      const payload = {
        ...rest,
        ...(portraitKey ? { portraitUrl: portraitKey } : {}),
      };
      const response = await api.post<Character>('/characters', payload);
      return response.data;
    },
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['characters'] });
      queryClient.invalidateQueries({ queryKey: ['campaign-characters'] });
    },
    onError: (err: unknown) => {
      const fieldMap = errorUtils.extractFieldErrors(err);
      if (fieldMap) {
        setFieldErrors(fieldMap);
      } else {
        errorUtils.showApiErrorToast(err);
      }
      const is400 = axios.isAxiosError(err) && err.response?.status === 400;
      if (!is400) {
        queryClient.invalidateQueries({ queryKey: ['characters'] });
        queryClient.invalidateQueries({ queryKey: ['campaign-characters'] });
      }
    },
  });

  const updateCharacterMutation = useMutation({
    mutationFn: async ({ id, char }: { id: string; char: Character }) => {
      const { portraitKey: _pk, portraitUrl: _pu, ...payload } = char as any;
      const response = await api.put<Character>(`/characters/${id}`, payload);
      return response.data;
    },
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['characters'] });
      queryClient.invalidateQueries({ queryKey: ['campaign-characters'] });
    },
    onError: (err: unknown) => {
      const fieldMap = errorUtils.extractFieldErrors(err);
      if (fieldMap) {
        setFieldErrors(fieldMap);
      } else {
        errorUtils.showApiErrorToast(err);
      }
      const is400 = axios.isAxiosError(err) && err.response?.status === 400;
      if (!is400) {
        queryClient.invalidateQueries({ queryKey: ['characters'] });
        queryClient.invalidateQueries({ queryKey: ['campaign-characters'] });
      }
    },
  });

  const submitReviewMutation = useMutation({
    mutationFn: async ({ id, char }: { id: string; char: Character }) => {
      const { portraitKey: _pk, portraitUrl: _pu, ...payload } = char as any;
      const response = await api.post<Character>(`/characters/${id}/submit-review`, payload);
      return response.data;
    },
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['characters'] });
      queryClient.invalidateQueries({ queryKey: ['campaign-characters'] });
      queryClient.invalidateQueries({ queryKey: REVIEW_TICKETS_KEY });
    },
    onError: (err: unknown) => {
      const fieldMap = errorUtils.extractFieldErrors(err);
      if (fieldMap) {
        setFieldErrors(fieldMap);
      } else {
        errorUtils.showApiErrorToast(err);
      }
      const is400 = axios.isAxiosError(err) && err.response?.status === 400;
      if (!is400) {
        queryClient.invalidateQueries({ queryKey: ['characters'] });
        queryClient.invalidateQueries({ queryKey: ['campaign-characters'] });
        queryClient.invalidateQueries({ queryKey: REVIEW_TICKETS_KEY });
      }
    },
  });

  const deleteCharacterMutation = useMutation({
    mutationFn: async (id: string) => {
      await api.delete(`/characters/${id}`);
    },
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['characters'] });
      queryClient.invalidateQueries({ queryKey: ['campaign-characters'] });
    },
  });

  const approveCharacterMutation = useMutation({
    mutationFn: async ({ campaignId, characterId, dmFeedback }: { campaignId: string; characterId: string; dmFeedback?: string }) => {
      const response = await api.post(`/campaigns/${campaignId}/approve-character/${characterId}`, { dmFeedback });
      return response.data;
    },
    onSuccess: (data: { name?: string } | undefined) => {
      toast.success(
        data?.name
          ? `Alterações de "${data.name}" aprovadas.`
          : 'Alterações aprovadas.'
      );
      queryClient.invalidateQueries({ queryKey: ['characters'] });
      queryClient.invalidateQueries({ queryKey: ['campaign-characters'] });
      queryClient.invalidateQueries({ queryKey: REVIEW_TICKETS_KEY });
      queryClient.invalidateQueries({ queryKey: NOTIFICATIONS_KEY });
    },
    onError: (err: unknown) => {
      errorUtils.showApiErrorToast(err);
      // O estado local pode estar defasado (ex.: pedido já resolvido); recarrega para refletir o servidor.
      queryClient.invalidateQueries({ queryKey: ['characters'] });
      queryClient.invalidateQueries({ queryKey: ['campaign-characters'] });
      queryClient.invalidateQueries({ queryKey: REVIEW_TICKETS_KEY });
      queryClient.invalidateQueries({ queryKey: NOTIFICATIONS_KEY });
    },
  });

  const rejectCharacterMutation = useMutation({
    mutationFn: async ({ campaignId, characterId, dmFeedback }: { campaignId: string; characterId: string; dmFeedback?: string }) => {
      const response = await api.post(`/campaigns/${campaignId}/reject-character/${characterId}`, { dmFeedback });
      return response.data;
    },
    onSuccess: (data: { name?: string } | undefined) => {
      toast.success(
        data?.name
          ? `Alterações de "${data.name}" recusadas.`
          : 'Alterações recusadas.'
      );
      queryClient.invalidateQueries({ queryKey: ['characters'] });
      queryClient.invalidateQueries({ queryKey: ['campaign-characters'] });
      queryClient.invalidateQueries({ queryKey: REVIEW_TICKETS_KEY });
      queryClient.invalidateQueries({ queryKey: NOTIFICATIONS_KEY });
    },
    onError: (err: unknown) => {
      errorUtils.showApiErrorToast(err);
      // O estado local pode estar defasado (ex.: pedido já resolvido); recarrega para refletir o servidor.
      queryClient.invalidateQueries({ queryKey: ['characters'] });
      queryClient.invalidateQueries({ queryKey: ['campaign-characters'] });
      queryClient.invalidateQueries({ queryKey: REVIEW_TICKETS_KEY });
      queryClient.invalidateQueries({ queryKey: NOTIFICATIONS_KEY });
    },
  });

  const levelUpCharacterMutation = useMutation({
    mutationFn: async ({ id, char }: { id: string; char?: Partial<Character> }) => {
      const { portraitKey: _pk, portraitUrl: _pu, ...payload } = (char || {}) as any;
      const response = await api.post(`/characters/${id}/level-up`, payload);
      return response.data;
    },
    onSuccess: (data) => {
      queryClient.invalidateQueries({ queryKey: ['characters'] });
      queryClient.invalidateQueries({ queryKey: ['campaign-characters'] });
      queryClient.invalidateQueries({ queryKey: REVIEW_TICKETS_KEY });
      queryClient.invalidateQueries({ queryKey: NOTIFICATIONS_KEY });
      toast.success(`Personagem evoluído com sucesso para o Nível ${data.level}!`);
    },
    onError: (error: any) => {
      queryClient.invalidateQueries({ queryKey: ['characters'] });
      queryClient.invalidateQueries({ queryKey: NOTIFICATIONS_KEY });
      const msg = error.response?.data?.detail || error.response?.data?.message || 'Falha ao evoluir o personagem.';
      toast.error(msg);
    },
  });

  const handleSaveCharacter = (updatedChar: Character, onSaved?: () => void) => {
    clearFieldErrors();
    const isExisting = characters.some((c) => c.id === updatedChar.id);
    const isDM = userRole === 'dm' || user?.role === 'ROLE_ADMIN';

    if (isExisting && updatedChar.id) {
      if (isDM) {
        updateCharacterMutation.mutate({ id: updatedChar.id, char: updatedChar });
      } else {
        submitReviewMutation.mutate({ id: updatedChar.id, char: updatedChar });
      }
    } else {
      createCharacterMutation.mutate(updatedChar);
    }

    // Optimistic cache update
    queryClient.setQueryData<Character[]>(['characters', userRole], (prev = []) => {
      const idx = prev.findIndex((c) => c.id === updatedChar.id);
      if (idx !== -1) {
        const copy = [...prev];
        copy[idx] = {
          ...updatedChar,
          isPendingDMReview: isDM ? false : true,
        };
        return copy;
      }
      return [updatedChar, ...prev];
    });

    onSaved?.();
  };

  const handleSilentUpdateCharacter = (updatedChar: Character) => {
    queryClient.setQueryData<Character[]>(['characters', userRole], (prev = []) => {
      const idx = prev.findIndex((c) => c.id === updatedChar.id);
      if (idx !== -1) {
        const copy = [...prev];
        copy[idx] = updatedChar;
        return copy;
      }
      return prev;
    });
  };

  const handleDeleteCharacter = (id: string) => {
    deleteCharacterMutation.mutate(id);
    queryClient.setQueryData<Character[]>(['characters'], (prev = []) => prev.filter((c) => c.id !== id));
  };

  const handleApproveCharacter = (id: string, dmFeedback?: string) => {
    const char = characters.find((c) => c.id === id);
    const campaignId = char?.campaignId || activeCampaignId;
    if (campaignId && !approveCharacterMutation.isPending && !rejectCharacterMutation.isPending) {
      approveCharacterMutation.mutate({ campaignId, characterId: id, dmFeedback });
    }
  };

  const handleRejectCharacter = (id: string, dmFeedback?: string) => {
    const char = characters.find((c) => c.id === id);
    const campaignId = char?.campaignId || activeCampaignId;
    if (campaignId && !approveCharacterMutation.isPending && !rejectCharacterMutation.isPending) {
      rejectCharacterMutation.mutate({ campaignId, characterId: id, dmFeedback });
    }
  };

  const handleLevelUpCharacter = (id: string, updatedChar?: Character, onComplete?: () => void) => {
    levelUpCharacterMutation.mutate(
      { id, char: updatedChar },
      {
        onSuccess: () => {
          onComplete?.();
        },
      }
    );
  };

  const handleImportCharacters = (imported: Character[]) => {
    queryClient.setQueryData(['characters'], imported);
  };

  return {
    characters,
    isLoadingCharacters,
    fieldErrors,
    clearFieldErrors,
    refetchCharacters,
    createCharacterMutation,
    updateCharacterMutation,
    submitReviewMutation,
    deleteCharacterMutation,
    approveCharacterMutation,
    rejectCharacterMutation,
    levelUpCharacterMutation,
    handleSaveCharacter,
    handleSilentUpdateCharacter,
    handleDeleteCharacter,
    handleApproveCharacter,
    handleRejectCharacter,
    handleLevelUpCharacter,
    handleImportCharacters,
  };
}

export async function updateCharacterPortrait(id: string, key: string): Promise<Character> {
  const response = await api.put<Character>(`/characters/${id}/portrait`, { portraitUrl: key });
  globalQueryClient.invalidateQueries({ queryKey: ['characters'] });
  globalQueryClient.invalidateQueries({ queryKey: ['campaign-characters'] });
  return response.data;
}

export async function removeCharacterPortrait(id: string): Promise<void> {
  await api.delete(`/characters/${id}/portrait`);
  globalQueryClient.invalidateQueries({ queryKey: ['characters'] });
  globalQueryClient.invalidateQueries({ queryKey: ['campaign-characters'] });
}

export async function updateCharacterCampaign(id: string, campaignId: string | null, fullChar: Character): Promise<Character> {
  const { portraitKey: _pk, portraitUrl: _pu, ...rest } = fullChar as any;
  const payload = {
    ...rest,
    campaignId: campaignId || null,
  };
  const response = await api.put<Character>(`/characters/${id}`, payload);
  globalQueryClient.invalidateQueries({ queryKey: ['characters'] });
  globalQueryClient.invalidateQueries({ queryKey: ['campaign-characters'] });
  return response.data;
}

