import axios from 'axios';
import { useAppStore } from '../store/useAppStore';
import { getRetryAfterSeconds, showApiErrorToast, showRateLimitToast } from '../hooks/useApiErrorToast';

declare module 'axios' {
  interface AxiosRequestConfig {
    /** Quando true, o interceptor global não mostra toast de erro: a tela trata a mensagem sozinha. */
    skipGlobalErrorToast?: boolean;
  }
}

export const api = axios.create({
  baseURL: (import.meta.env?.VITE_API_URL as string) || 'http://localhost:8080/api',
  headers: {
    'Content-Type': 'application/json',
  },
});

api.interceptors.request.use(
  (config) => {
    const token = useAppStore.getState().token;
    if (token) {
      config.headers.Authorization = `Bearer ${token}`;
    }
    return config;
  },
  (error) => {
    return Promise.reject(error);
  }
);

api.interceptors.response.use(
  (response) => response,
  (error) => {
    if (error.response) {
      const status = error.response.status;

      if (status === 401) {
        // Avoid logout loop if 401 is returned on login/register
        const isAuthUrl = error.config?.url?.includes('/auth/');
        if (!isAuthUrl) {
          useAppStore.getState().logout();
        }
      } else if (error.config?.skipGlobalErrorToast) {
        // A tela que fez a chamada mostra o próprio erro (evita toast duplicado)
      } else if (status === 429) {
        showRateLimitToast(getRetryAfterSeconds(error));
      } else if (status === 403 || status === 404 || status >= 500) {
        showApiErrorToast(error);
      }
      // Note: Status 400 is deliberately omitted here. Validation failures are field-mapped
      // by Plan 05-08 at the mutation level, and a generic toast here would double-report them.
    }

    return Promise.reject(error);
  }
);

export default api;

export {
  getCampaignNpcs,
  createCampaignNpc,
  updateCampaignNpc,
  deleteCampaignNpc,
  promoteCampaignNpc,
  getSystemNpcTemplates,
  useCampaignNpcs,
  useSystemNpcTemplates,
  useCreateNpcMutation,
  useUpdateNpcMutation,
  useDeleteNpcMutation,
  usePromoteNpcMutation,
} from '../hooks/useNpcMutations';
export type {
  CampaignNpcItem,
  CampaignNpcInput,
  NpcCombatData,
  SystemNpcTemplate,
} from '../hooks/useNpcMutations';
