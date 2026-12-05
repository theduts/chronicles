import axios, { type AxiosError } from 'axios';
import { useAppStore } from '../store/useAppStore';
import { getRetryAfterSeconds, showApiErrorToast, showRateLimitToast } from '../hooks/useApiErrorToast';
import { decideUnauthorized } from '../utils/unauthorizedDecision';

declare module 'axios' {
  interface AxiosRequestConfig {
    /** Quando true, o interceptor global não mostra toast de erro: a tela trata a mensagem sozinha. */
    skipGlobalErrorToast?: boolean;
    /** Uso interno: evita loop infinito ao repetir uma requisição após troca de token em outra aba/mutação. */
    _retriedWithFreshToken?: boolean;
    /** Uso interno: id do usuário logado quando a requisição saiu (a repetição só usa token do mesmo usuário). */
    _sentUserId?: string | null;
    /** A própria requisição de troca de credencial: um 401 nela não espera por {@link trackCredentialChange}. */
    credentialChange?: boolean;
  }
}

/**
 * Troca de credencial em andamento (e-mail, senha, sair de todos os dispositivos). Enquanto ela não termina,
 * o servidor já pode ter revogado o token atual sem que o token novo tenha chegado: um 401 nesse intervalo
 * espera a troca terminar antes de decidir entre repetir a requisição e deslogar.
 */
let pendingCredentialChange: Promise<unknown> | null = null;

/**
 * Envolve a chamada que troca credenciais. A promessa só deve resolver depois que o token novo foi gravado
 * na store (gravar dentro da própria função passada aqui, não no onSuccess da mutação).
 */
export function trackCredentialChange<T>(operation: Promise<T>): Promise<T> {
  const tracked = operation.finally(() => {
    if (pendingCredentialChange === tracked) {
      pendingCredentialChange = null;
    }
  });
  pendingCredentialChange = tracked;
  return tracked;
}

export const api = axios.create({
  baseURL: (import.meta.env?.VITE_API_URL as string) || 'http://localhost:8080/api',
  headers: {
    'Content-Type': 'application/json',
  },
});

/**
 * Chamado quando um 403/404 vem de uma URL /campaigns/{id}: a tela decide se o usuário perdeu
 * o acesso à campanha (D-15) e silencia o erro, ou mostra o toast normal.
 */
export type CampaignAccessLostHandler = (campaignId: string, error: AxiosError) => void;

let campaignAccessLostHandler: CampaignAccessLostHandler | null = null;

export function setCampaignAccessLostHandler(handler: CampaignAccessLostHandler | null) {
  campaignAccessLostHandler = handler;
}

const CAMPAIGN_URL_REGEX = /(?:^|\/)campaigns\/([0-9a-fA-F-]{36})(?:[/?]|$)/;

function extractCampaignId(url: string | undefined): string | null {
  if (!url) return null;
  const match = CAMPAIGN_URL_REGEX.exec(url);
  return match ? match[1] : null;
}

api.interceptors.request.use(
  (config) => {
    const { token, user } = useAppStore.getState();
    if (token) {
      config.headers.Authorization = `Bearer ${token}`;
    }
    config._sentUserId = user?.id ?? null;
    return config;
  },
  (error) => {
    return Promise.reject(error);
  }
);

api.interceptors.response.use(
  (response) => response,
  async (error) => {
    if (error.response) {
      const status = error.response.status;

      if (status === 401) {
        // Avoid logout loop if 401 is returned on login/register
        const isAuthUrl = error.config?.url?.includes('/auth/');
        if (!isAuthUrl) {
          const authHeader = error.config?.headers?.Authorization;
          const sentToken =
            typeof authHeader === 'string' && authHeader.startsWith('Bearer ')
              ? authHeader.slice(7)
              : null;
          if (sentToken && pendingCredentialChange && !error.config?.credentialChange) {
            await pendingCredentialChange.catch(() => undefined);
          }
          const { token: currentToken, user: currentUser } = useAppStore.getState();
          const action = decideUnauthorized({
            sentToken,
            currentToken,
            sentUserId: error.config?._sentUserId,
            currentUserId: currentUser?.id,
            alreadyRetried: Boolean(error.config?._retriedWithFreshToken),
          });

          if (action === 'retry' && currentToken) {
            // Outra aba ou uma troca de credencial já gravou um token novo do mesmo usuário
            error.config._retriedWithFreshToken = true;
            error.config.headers.Authorization = `Bearer ${currentToken}`;
            return api(error.config);
          }
          if (action === 'logout') {
            useAppStore.getState().logout();
          }
        }
      } else if (error.config?.skipGlobalErrorToast) {
        // A tela que fez a chamada mostra o próprio erro (evita toast duplicado)
      } else if (status === 429) {
        showRateLimitToast(getRetryAfterSeconds(error));
      } else if (status === 403 || status === 404) {
        const campaignId = extractCampaignId(error.config?.url);
        if (campaignAccessLostHandler && campaignId) {
          campaignAccessLostHandler(campaignId, error);
        } else {
          showApiErrorToast(error);
        }
      } else if (status >= 500) {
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
