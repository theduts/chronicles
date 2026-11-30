import { useRef, useCallback } from 'react';
import { toast } from 'sonner';
import { useAppStore } from '../store/useAppStore';
import { api } from '../services/api';

export function useViewModeMutation() {
  const { viewRole, setViewRole: setStoreViewRole } = useAppStore();
  const debounceRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  const abortControllerRef = useRef<AbortController | null>(null);
  // Último modo confirmado pelo servidor: é para ele que a UI volta se o PATCH falhar.
  const confirmedModeRef = useRef(viewRole);

  const setViewMode = useCallback(
    (target: 'player' | 'dm') => {
      if (target === viewRole && !debounceRef.current) {
        return;
      }

      const previousMode = viewRole;
      if (!debounceRef.current) {
        confirmedModeRef.current = viewRole;
      }

      setStoreViewRole(target);
      console.debug(
        `[ViewMode] Optimistic update: ${previousMode} -> ${target}. Queuing PATCH /api/users/me/view-mode (300ms debounce)`
      );

      if (debounceRef.current) {
        clearTimeout(debounceRef.current);
      }
      if (abortControllerRef.current) {
        abortControllerRef.current.abort();
      }

      abortControllerRef.current = new AbortController();
      const currentAbortController = abortControllerRef.current;

      debounceRef.current = setTimeout(async () => {
        debounceRef.current = null;
        const payload = {
          mode: target.toUpperCase(), // 'PLAYER' or 'DM'
        };

        try {
          console.debug('[ViewMode] Dispatching PATCH /api/users/me/view-mode:', payload);

          await api.patch('/users/me/view-mode', payload, {
            signal: currentAbortController.signal,
          });

          confirmedModeRef.current = target;
          console.debug('[ViewMode] PATCH /api/users/me/view-mode completed successfully:', payload);
        } catch (error: any) {
          if (error.name === 'CanceledError' || error.message === 'canceled') {
            console.debug('[ViewMode] Request aborted by subsequent toggle, ignoring error.');
            return;
          }

          console.error('[ViewMode] Request failed:', error);

          // Revert the state
          setStoreViewRole(confirmedModeRef.current);

          if (error.response?.status === 429) {
            toast.error('Calma ae! Que indecisão é essa? Esperar esfriar primeiro!');
          } else {
            toast.error('Erro ao atualizar o modo de visualização.');
          }
        }
      }, 300);
    },
    [viewRole, setStoreViewRole]
  );

  const toggleViewMode = useCallback(() => {
    setViewMode(viewRole === 'player' ? 'dm' : 'player');
  }, [viewRole, setViewMode]);

  return { toggleViewMode, setViewMode, currentRole: viewRole };
}
