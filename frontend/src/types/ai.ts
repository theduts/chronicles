export type AiProviderId = 'GEMINI' | 'OPENAI' | 'CLAUDE' | 'GROK';

export type AiTargetType =
  | 'CHARACTER_BACKGROUND'
  | 'CHRONICLE_DIARY'
  | 'CAMPAIGN_HISTORY'
  | 'LORE_DEITY'
  | 'LORE_FACTION'
  | 'LORE_LOCATION'
  | 'LORE_MAP'
  | 'LORE_PERSONA'
  | 'NPC_DESCRIPTION'
  | 'BESTIARY_LORE';

export type AiAssistMode = 'GENERATE' | 'IMPROVE';
export type AiTextLength = 'SHORT' | 'MEDIUM' | 'LONG';
export type AiTone = 'NEUTRAL' | 'DARK' | 'EPIC' | 'MYSTERIOUS' | 'DRAMATIC' | 'LIGHT';
export type AiStyle = 'NARRATIVE' | 'DESCRIPTIVE' | 'CONCISE' | 'LITERARY';
export type AiStorageMode = 'local' | 'session';

export interface AiModelOption {
  id: string;
  label: string;
  tier: string;
  defaultModel: boolean;
}

export interface AiProviderCatalogItem {
  id: AiProviderId;
  displayName: string;
  recommended: boolean;
  badge?: string | null;
  docsUrl: string;
  models: AiModelOption[];
}

export interface AiProviderCatalogResponse {
  maxImproveInputChars: number;
  providers: AiProviderCatalogItem[];
}

export interface StoredAiConfig {
  provider: AiProviderId;
  model: string;
  useCustomModel: boolean;
  customModel: string;
  apiKey: string;
  storageMode: AiStorageMode;
}

export interface AiAssistPayload {
  provider: AiProviderId;
  model: string;
  targetType: AiTargetType;
  mode: AiAssistMode;
  length: AiTextLength;
  tone: AiTone;
  style: AiStyle;
  currentText?: string;
  instruction?: string;
  context?: Record<string, unknown>;
}

export interface AiAssistResult {
  text: string;
  provider: AiProviderId;
  model: string;
  maxChars: number;
}

export interface AiTestResult {
  ok: boolean;
  provider: AiProviderId;
  model: string;
}

export const AI_MAX_IMPROVE_INPUT_CHARS = 15_000;
export const AI_MAX_INSTRUCTION_CHARS = 300;
