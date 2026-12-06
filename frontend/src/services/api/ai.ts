import axios from 'axios';
import { api } from '../api';
import type {
  AiAssistPayload,
  AiAssistResult,
  AiProviderCatalogResponse,
  AiProviderId,
  AiTestResult,
} from '../../types/ai';

export const AI_API_KEY_HEADER = 'X-AI-Api-Key';

export async function fetchAiProviders(): Promise<AiProviderCatalogResponse> {
  const { data } = await api.get<AiProviderCatalogResponse>('/ai/providers');
  return data;
}

export async function testAiConnection(
  provider: AiProviderId,
  model: string,
  apiKey: string
): Promise<AiTestResult> {
  const { data } = await api.post<AiTestResult>(
    '/ai/test',
    { provider, model },
    {
      headers: { [AI_API_KEY_HEADER]: apiKey },
      skipGlobalErrorToast: true,
    }
  );
  return data;
}

export async function requestAiAssist(
  payload: AiAssistPayload,
  apiKey: string,
  signal?: AbortSignal
): Promise<AiAssistResult> {
  const { data } = await api.post<AiAssistResult>('/ai/assist', payload, {
    headers: { [AI_API_KEY_HEADER]: apiKey },
    skipGlobalErrorToast: true,
    signal,
  });
  return data;
}

export function extractAiErrorMessage(error: unknown): string {
  if (axios.isCancel(error) || (error instanceof Error && error.name === 'CanceledError')) {
    return 'Geração cancelada.';
  }
  if (axios.isAxiosError(error)) {
    const status = error.response?.status;
    const data = error.response?.data as
      | { code?: string; detail?: string; message?: string; retryAfterSeconds?: number }
      | undefined;

    if (status === 429 || data?.code === 'AI_RATE_LIMITED') {
      const retry = data?.retryAfterSeconds;
      if (retry && !Number.isNaN(retry)) {
        return `Muitas solicitações ao assistente de IA. Aguarde ${retry}s para tentar novamente.`;
      }
      return data?.detail || 'Muitas solicitações ao assistente de IA. Aguarde alguns segundos.';
    }
    if (data?.detail) {
      return data.detail;
    }
    if (data?.message) {
      return data.message;
    }
    if (status === 504) {
      return 'O provedor de IA demorou demais para responder. Tente um texto mais curto ou outro modelo.';
    }
    if (status && status >= 500) {
      return 'O provedor de IA está temporariamente indisponível. Tente novamente em instantes.';
    }
  }
  return 'Não foi possível concluir a geração com IA. Verifique sua chave e tente novamente.';
}
