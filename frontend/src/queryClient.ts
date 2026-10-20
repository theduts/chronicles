import { QueryClient } from '@tanstack/react-query';
import { useAppStore } from './store/useAppStore';

export const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      refetchOnWindowFocus: false,
      retry: 1,
    },
  },
});

// As chaves de cache não carregam o id do usuário (['invites', 'received'], ['campaigns', role], ...).
// Qualquer troca de token (logout, 401 forçado ou outra conta no mesmo navegador) descarta o cache inteiro,
// para o usuário seguinte nunca ver convites, badge e campanhas do anterior (WR-08).
useAppStore.subscribe((state, prevState) => {
  if (state.token !== prevState.token) {
    void queryClient.cancelQueries();
    queryClient.clear();
  }
});
