import { useCallback } from 'react';
import axios from 'axios';
import { toast } from 'sonner';
import { useAppStore } from '../store/useAppStore';
import { api } from '../services/api';

// Fila serializada em escopo de módulo: todas as instâncias do hook (ViewRoleToggle, MainApp, etc.)
// compartilham o mesmo debounce, AbortController e último modo confirmado pelo servidor.
let pendingTimer: ReturnType<typeof setTimeout> | null = null;
let activeAbortController: AbortController | null = null;
let confirmedMode: 'player' | 'dm' | null = null;

export function resetViewModeMutation() {
  if (pendingTimer) {
    clearTimeout(pendingTimer);
    pendingTimer = null;
  }
  if (activeAbortController) {
    activeAbortController.abort();
    activeAbortController = null;
  }
  confirmedMode = null;
}

useAppStore.subscribe((state, prevState) => {
  if ((!state.token && prevState.token) || (state.sessionSynced && !prevState.sessionSynced)) {
    resetViewModeMutation();
  }
});

export function useViewModeMutation() {
  const viewRole = useAppStore((state) => state.viewRole);

  const setViewMode = useCallback((target: 'player' | 'dm') => {
    const store = useAppStore.getState();
    const currentMode = store.viewRole;

    if (target === currentMode && !pendingTimer && !activeAbortController) {
      return;
    }

    if (confirmedMode === null) {
      confirmedMode = currentMode;
    }

    store.setViewRole(target);
    console.debug(
      `[ViewMode] Optimistic update: ${currentMode} -> ${target}. Queuing PATCH /api/users/me/view-mode (300ms debounce)`
    );

    if (pendingTimer) {
      clearTimeout(pendingTimer);
    }
    if (activeAbortController) {
      activeAbortController.abort();
    }

    const currentAbortController = new AbortController();
    activeAbortController = currentAbortController;

    pendingTimer = setTimeout(async () => {
      pendingTimer = null;
      const payload = {
        mode: target.toUpperCase(), // 'PLAYER' or 'DM'
      };

      try {
        console.debug('[ViewMode] Dispatching PATCH /api/users/me/view-mode:', payload);

        await api.patch('/users/me/view-mode', payload, {
          signal: currentAbortController.signal,
          skipGlobalErrorToast: true,
        });

        if (activeAbortController === currentAbortController) {
          activeAbortController = null;
          confirmedMode = null;
        }
        console.debug('[ViewMode] PATCH /api/users/me/view-mode completed successfully:', payload);
      } catch (error: unknown) {
        if (
          axios.isCancel(error) ||
          (error instanceof Error && (error.name === 'CanceledError' || error.message === 'canceled'))
        ) {
          console.debug('[ViewMode] Request aborted by subsequent toggle, ignoring error.');
          return;
        }

        console.error('[ViewMode] Request failed:', error);

        const revertTo = confirmedMode;
        if (activeAbortController === currentAbortController) {
          activeAbortController = null;
          confirmedMode = null;
        }

        if (axios.isAxiosError(error) && error.response?.status === 401) {
          return;
        }

        if (revertTo !== null) {
          useAppStore.getState().setViewRole(revertTo);
        }

        if (axios.isAxiosError(error) && error.response?.status === 429) {
          toast.error('Calma ae! Que indecisão é essa? Esperar esfriar primeiro!');
        } else {
          toast.error('Erro ao atualizar o modo de visualização.');
        }
      }
    }, 300);
  }, []);

  const toggleViewMode = useCallback(() => {
    const current = useAppStore.getState().viewRole;
    setViewMode(current === 'player' ? 'dm' : 'player');
  }, [setViewMode]);

  return { toggleViewMode, setViewMode, currentRole: viewRole };
}
