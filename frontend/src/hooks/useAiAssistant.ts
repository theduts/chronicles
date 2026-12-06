import { useEffect, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { useAppStore } from '../store/useAppStore';
import { fetchAiProviders } from '../services/api/ai';
import {
  AI_CONFIG_CHANGED_EVENT,
  clearUserAiConfig,
  getEffectiveAiModel,
  isAiConfigReady,
  loadUserAiConfig,
  saveUserAiConfig,
} from '../utils/aiConfigStorage';
import type { StoredAiConfig } from '../types/ai';

export const AI_PROVIDERS_QUERY_KEY = ['ai-providers'] as const;

export function useAiProvidersQuery(enabled = true) {
  return useQuery({
    queryKey: AI_PROVIDERS_QUERY_KEY,
    queryFn: fetchAiProviders,
    enabled,
    staleTime: 10 * 60 * 1000,
    retry: 1,
  });
}

export function useAiConfig() {
  const userId = useAppStore((s) => s.user?.id ?? null);
  const [config, setConfig] = useState<StoredAiConfig | null>(() => loadUserAiConfig(userId));

  useEffect(() => {
    setConfig(loadUserAiConfig(userId));
  }, [userId]);

  useEffect(() => {
    const handleChanged = () => {
      setConfig(loadUserAiConfig(userId));
    };
    window.addEventListener(AI_CONFIG_CHANGED_EVENT, handleChanged);
    window.addEventListener('storage', handleChanged);
    return () => {
      window.removeEventListener(AI_CONFIG_CHANGED_EVENT, handleChanged);
      window.removeEventListener('storage', handleChanged);
    };
  }, [userId]);

  const save = (next: StoredAiConfig) => {
    saveUserAiConfig(userId, next);
    setConfig(loadUserAiConfig(userId));
  };

  const clear = () => {
    clearUserAiConfig(userId);
    setConfig(null);
  };

  return {
    userId,
    config,
    isReady: isAiConfigReady(config),
    effectiveModel: config ? getEffectiveAiModel(config) : '',
    save,
    clear,
  };
}
