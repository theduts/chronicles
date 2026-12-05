import { useMutation, useQuery } from '@tanstack/react-query';
import { api } from '../services/api';

export interface AccountDeletionCharacterItem {
  id: string;
  name: string;
  level: number;
}

export interface AccountDeletionCampaignItem {
  id: string;
  name: string;
  createdAt: string | null;
  linkedPlayersCount: number;
  chroniclesCount: number;
  galleryCount: number;
  personasCount: number;
  deitiesCount: number;
  locationsCount: number;
  mapsCount: number;
  factionsCount: number;
  npcsCount: number;
  customBeastsCount: number;
  contractsCount: number;
}

export interface AccountDeletionSummary {
  email: string;
  characters: AccountDeletionCharacterItem[];
  campaigns: AccountDeletionCampaignItem[];
  notesCount: number;
  totalNpcsCount: number;
  totalCustomBeastsCount: number;
}

export interface DeleteAccountPayload {
  password: string;
  confirmationEmail: string;
}

export const ACCOUNT_DELETION_SUMMARY_KEY = ['account-deletion-summary'] as const;

export function useAccountDeletionSummary(enabled: boolean) {
  return useQuery<AccountDeletionSummary>({
    queryKey: ACCOUNT_DELETION_SUMMARY_KEY,
    queryFn: async () => {
      const response = await api.get<AccountDeletionSummary>('/users/me/deletion-summary', {
        skipGlobalErrorToast: true,
      });
      return response.data;
    },
    enabled,
    staleTime: 0,
    gcTime: 0,
    retry: 1,
  });
}

export function useDeleteAccountMutation() {
  return useMutation<void, unknown, DeleteAccountPayload>({
    mutationFn: async (payload) => {
      await api.delete('/users/me', {
        data: payload,
        skipGlobalErrorToast: true,
      });
    },
  });
}
