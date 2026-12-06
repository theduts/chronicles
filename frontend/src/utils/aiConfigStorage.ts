import type { AiProviderId, AiStorageMode, StoredAiConfig } from '../types/ai';

export const AI_CONFIG_KEY_PREFIX = 'chronicles_ai_config:';
export const AI_CONFIG_CHANGED_EVENT = 'chronicles:ai-config-changed';

export interface StorageLike {
  getItem(key: string): string | null;
  setItem(key: string, value: string): void;
  removeItem(key: string): void;
}

export function buildAiConfigStorageKey(userId: string): string {
  return `${AI_CONFIG_KEY_PREFIX}${userId}`;
}

export function getEffectiveAiModel(config: Pick<StoredAiConfig, 'model' | 'useCustomModel' | 'customModel'>): string {
  if (config.useCustomModel) {
    return String(config.customModel ?? '').trim();
  }
  return String(config.model ?? '').trim();
}

export function isAiConfigReady(config: StoredAiConfig | null | undefined): boolean {
  if (!config) return false;
  return String(config.apiKey ?? '').trim().length > 0 && getEffectiveAiModel(config).length > 0;
}

function getBrowserStorages(): { local: StorageLike | null; session: StorageLike | null } {
  if (typeof window === 'undefined') {
    return { local: null, session: null };
  }
  try {
    return { local: window.localStorage, session: window.sessionStorage };
  } catch {
    return { local: null, session: null };
  }
}

function parseConfig(raw: string | null, fallbackMode: AiStorageMode): StoredAiConfig | null {
  if (!raw) return null;
  try {
    const parsed = JSON.parse(raw) as Partial<StoredAiConfig>;
    const validProviders: AiProviderId[] = ['GEMINI', 'OPENAI', 'CLAUDE', 'GROK'];
    if (!parsed.provider || !validProviders.includes(parsed.provider)) {
      return null;
    }
    return {
      provider: parsed.provider,
      model: String(parsed.model ?? '').trim(),
      useCustomModel: Boolean(parsed.useCustomModel),
      customModel: String(parsed.customModel ?? '').trim(),
      apiKey: String(parsed.apiKey ?? '').trim(),
      storageMode: parsed.storageMode === 'session' || parsed.storageMode === 'local'
        ? parsed.storageMode
        : fallbackMode,
    };
  } catch {
    return null;
  }
}

export function loadUserAiConfig(
  userId: string | null | undefined,
  storages = getBrowserStorages()
): StoredAiConfig | null {
  if (!userId) return null;
  const key = buildAiConfigStorageKey(userId);
  // Prioriza sessionStorage se o usuário escolheu sessão atual; senão localStorage
  try {
    const fromSession = storages.session ? parseConfig(storages.session.getItem(key), 'session') : null;
    if (fromSession) return fromSession;
  } catch {
    // ignore storage errors
  }
  try {
    const fromLocal = storages.local ? parseConfig(storages.local.getItem(key), 'local') : null;
    if (fromLocal) return fromLocal;
  } catch {
    // ignore storage errors
  }
  return null;
}

export function saveUserAiConfig(
  userId: string | null | undefined,
  config: StoredAiConfig,
  storages = getBrowserStorages()
): void {
  if (!userId) return;
  const key = buildAiConfigStorageKey(userId);
  const normalized: StoredAiConfig = {
    provider: config.provider,
    model: String(config.model ?? '').trim(),
    useCustomModel: Boolean(config.useCustomModel),
    customModel: String(config.customModel ?? '').trim(),
    apiKey: String(config.apiKey ?? '').trim(),
    storageMode: config.storageMode === 'session' ? 'session' : 'local',
  };
  const serialized = JSON.stringify(normalized);

  try {
    if (normalized.storageMode === 'session') {
      storages.session?.setItem(key, serialized);
      storages.local?.removeItem(key);
    } else {
      storages.local?.setItem(key, serialized);
      storages.session?.removeItem(key);
    }
  } catch {
    // ignore quota/private mode errors
  }

  if (typeof window !== 'undefined') {
    window.dispatchEvent(new CustomEvent(AI_CONFIG_CHANGED_EVENT, { detail: { userId } }));
  }
}

export function clearUserAiConfig(
  userId: string | null | undefined,
  storages = getBrowserStorages()
): void {
  if (!userId) return;
  const key = buildAiConfigStorageKey(userId);
  try {
    storages.local?.removeItem(key);
  } catch {
    // ignore
  }
  try {
    storages.session?.removeItem(key);
  } catch {
    // ignore
  }
  if (typeof window !== 'undefined') {
    window.dispatchEvent(new CustomEvent(AI_CONFIG_CHANGED_EVENT, { detail: { userId } }));
  }
}
