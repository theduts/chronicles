import React, { useEffect, useMemo, useState } from 'react';
import {
  CheckCircle2,
  ExternalLink,
  Eye,
  EyeOff,
  KeyRound,
  Loader2,
  ShieldCheck,
  Sparkles,
  Trash2,
  AlertCircle,
} from 'lucide-react';
import { toast } from 'sonner';
import Toggle from '../Toggle';
import CustomSelect from '../CustomSelect';
import { useAiConfig, useAiProvidersQuery } from '../../hooks/useAiAssistant';
import { extractAiErrorMessage, testAiConnection } from '../../services/api/ai';
import { getEffectiveAiModel } from '../../utils/aiConfigStorage';
import type { AiProviderCatalogItem, AiProviderId, AiStorageMode } from '../../types/ai';

const FALLBACK_PROVIDERS: AiProviderCatalogItem[] = [
  {
    id: 'GEMINI',
    displayName: 'Google Gemini',
    recommended: true,
    badge: 'Gratuito disponível',
    docsUrl: 'https://aistudio.google.com/apikey',
    models: [
      { id: 'gemini-2.5-flash-lite', label: 'Gemini 2.5 Flash-Lite', tier: 'Econômico / Rápido', defaultModel: false },
      { id: 'gemini-2.5-flash', label: 'Gemini 2.5 Flash', tier: 'Equilibrado', defaultModel: true },
      { id: 'gemini-2.5-pro', label: 'Gemini 2.5 Pro', tier: 'Avançado', defaultModel: false },
    ],
  },
  {
    id: 'OPENAI',
    displayName: 'OpenAI',
    recommended: false,
    docsUrl: 'https://platform.openai.com/api-keys',
    models: [
      { id: 'gpt-4.1-nano', label: 'GPT-4.1 Nano', tier: 'Econômico / Rápido', defaultModel: false },
      { id: 'gpt-4.1-mini', label: 'GPT-4.1 Mini', tier: 'Equilibrado', defaultModel: true },
      { id: 'gpt-4.1', label: 'GPT-4.1', tier: 'Avançado', defaultModel: false },
    ],
  },
  {
    id: 'CLAUDE',
    displayName: 'Anthropic Claude',
    recommended: false,
    docsUrl: 'https://console.anthropic.com/settings/keys',
    models: [
      { id: 'claude-haiku-4-5', label: 'Claude Haiku 4.5', tier: 'Econômico / Rápido', defaultModel: false },
      { id: 'claude-sonnet-4-5', label: 'Claude Sonnet 4.5', tier: 'Equilibrado', defaultModel: true },
      { id: 'claude-opus-4-5', label: 'Claude Opus 4.5', tier: 'Avançado', defaultModel: false },
    ],
  },
  {
    id: 'GROK',
    displayName: 'xAI Grok',
    recommended: false,
    docsUrl: 'https://console.x.ai/',
    models: [
      { id: 'grok-3-mini', label: 'Grok 3 Mini', tier: 'Econômico / Rápido', defaultModel: false },
      { id: 'grok-3', label: 'Grok 3', tier: 'Equilibrado', defaultModel: true },
      { id: 'grok-4-fast-non-reasoning', label: 'Grok 4 Fast', tier: 'Avançado', defaultModel: false },
    ],
  },
];

const CUSTOM_MODEL_SENTINEL = '__CUSTOM__';

interface AiSettingsSectionProps {
  highlighted?: boolean;
}

export default function AiSettingsSection({ highlighted = false }: AiSettingsSectionProps) {
  const { data: catalog } = useAiProvidersQuery(true);
  const providers = useMemo(
    () => (catalog?.providers && catalog.providers.length > 0 ? catalog.providers : FALLBACK_PROVIDERS),
    [catalog]
  );

  const { config, isReady, save, clear } = useAiConfig();

  const [provider, setProvider] = useState<AiProviderId>(config?.provider ?? 'GEMINI');
  const [model, setModel] = useState<string>(config?.model ?? 'gemini-2.5-flash');
  const [useCustomModel, setUseCustomModel] = useState<boolean>(config?.useCustomModel ?? false);
  const [customModel, setCustomModel] = useState<string>(config?.customModel ?? '');
  const [apiKey, setApiKey] = useState<string>(config?.apiKey ?? '');
  const [storageMode, setStorageMode] = useState<AiStorageMode>(config?.storageMode ?? 'local');
  const [showKey, setShowKey] = useState(false);

  const [isTesting, setIsTesting] = useState(false);
  const [testFeedback, setTestFeedback] = useState<{ kind: 'success' | 'error'; message: string } | null>(null);

  useEffect(() => {
    if (!config) return;
    setProvider(config.provider);
    setModel(config.model);
    setUseCustomModel(config.useCustomModel);
    setCustomModel(config.customModel);
    setApiKey(config.apiKey);
    setStorageMode(config.storageMode);
  }, [config]);

  const activeProvider = useMemo(
    () => providers.find((p) => p.id === provider) ?? providers[0],
    [providers, provider]
  );

  const handleProviderChange = (nextProvider: AiProviderId) => {
    setProvider(nextProvider);
    setTestFeedback(null);
    const found = providers.find((p) => p.id === nextProvider);
    const defaultModel = found?.models.find((m) => m.defaultModel) ?? found?.models[0];
    if (defaultModel) {
      setModel(defaultModel.id);
      setUseCustomModel(false);
    }
  };

  const handleModelSelectChange = (value: string) => {
    setTestFeedback(null);
    if (value === CUSTOM_MODEL_SENTINEL) {
      setUseCustomModel(true);
    } else {
      setUseCustomModel(false);
      setModel(value);
    }
  };

  const effectiveModel = getEffectiveAiModel({ model, useCustomModel, customModel });
  const canSaveOrTest = apiKey.trim().length > 0 && effectiveModel.length > 0;

  const handleSave = () => {
    if (!canSaveOrTest) {
      setTestFeedback({ kind: 'error', message: 'Informe um modelo válido e sua chave de API.' });
      return;
    }
    save({
      provider,
      model,
      useCustomModel,
      customModel: customModel.trim(),
      apiKey: apiKey.trim(),
      storageMode,
    });
    setTestFeedback(null);
    toast.success('Configuração de Assistente AI salva neste navegador.');
  };

  const handleTest = async () => {
    if (!canSaveOrTest) {
      setTestFeedback({ kind: 'error', message: 'Informe um modelo válido e sua chave de API antes de testar.' });
      return;
    }
    setIsTesting(true);
    setTestFeedback(null);
    try {
      await testAiConnection(provider, effectiveModel, apiKey.trim());
      save({
        provider,
        model,
        useCustomModel,
        customModel: customModel.trim(),
        apiKey: apiKey.trim(),
        storageMode,
      });
      setTestFeedback({
        kind: 'success',
        message: `Conexão validada com ${activeProvider.displayName} (${effectiveModel}). Configuração salva!`,
      });
    } catch (err) {
      setTestFeedback({
        kind: 'error',
        message: extractAiErrorMessage(err),
      });
    } finally {
      setIsTesting(false);
    }
  };

  const handleClear = () => {
    clear();
    setApiKey('');
    setTestFeedback(null);
    toast.info('Chave de Assistente AI removida deste navegador.');
  };

  const modelOptions = useMemo(() => {
    const curated = (activeProvider?.models ?? []).map((m) => ({
      value: m.id,
      label: `${m.label} • ${m.tier}`,
    }));
    curated.push({ value: CUSTOM_MODEL_SENTINEL, label: 'Modelo customizado (digitar ID)...' });
    return curated;
  }, [activeProvider]);

  return (
    <section
      id="settings-ai-section"
      className={`space-y-4 bg-surface-container-low border p-5 rounded-none transition-colors ${
        highlighted ? 'border-primary shadow-md' : 'border-outline-variant/40'
      }`}
    >
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h4 className="font-serif text-base text-primary tracking-widest uppercase flex items-center gap-2">
          <Sparkles className="w-4 h-4 text-primary shrink-0" />
          <span>Configuração de Assistente AI</span>
        </h4>
        {isReady && (
          <span className="inline-flex items-center gap-1 px-2 py-0.5 border border-emerald-500/40 bg-emerald-950/30 text-emerald-400 font-mono text-micro font-bold uppercase tracking-widest">
            <CheckCircle2 className="w-3 h-3" />
            Ativo
          </span>
        )}
      </div>

      <p className="font-sans text-xs text-on-surface-variant leading-relaxed">
        Use sua própria chave de API (BYOK) para gerar ou melhorar backgrounds, crônicas, histórias, NPCs, enciclopédia e bestiário.
      </p>

      {/* Provedor */}
      <div className="space-y-1.5">
        <label className="font-sans text-micro font-bold text-on-surface-variant uppercase tracking-widest block">
          Provedor
        </label>
        <div className="grid grid-cols-2 gap-2">
          {providers.map((item) => {
            const active = item.id === provider;
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => handleProviderChange(item.id)}
                className={`p-2.5 border text-left transition-all cursor-pointer rounded-none ${
                  active
                    ? 'bg-primary/15 border-primary text-on-surface'
                    : 'bg-surface-container border-outline-variant/60 text-on-surface-variant hover:border-primary/50 hover:text-on-surface'
                }`}
              >
                <div className="flex items-center justify-between gap-1">
                  <span className="font-sans text-xs font-bold truncate">{item.displayName}</span>
                  {item.recommended && (
                    <span className="font-mono text-micro uppercase tracking-widest text-primary shrink-0">
                      ★
                    </span>
                  )}
                </div>
                {item.badge && (
                  <span className="block font-sans text-micro text-primary/90 font-semibold mt-0.5 truncate">
                    {item.badge}
                  </span>
                )}
              </button>
            );
          })}
        </div>
      </div>

      {/* Mini guia rápido do Gemini (ou link direto do provedor escolhido) */}
      {activeProvider && (
        <div className="bg-surface-container border border-outline-variant/40 p-3 space-y-1.5">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <span className="font-sans text-micro font-bold uppercase tracking-widest text-on-surface">
              {activeProvider.recommended
                ? 'Como obter uma chave gratuita no Gemini'
                : `Chave de API — ${activeProvider.displayName}`}
            </span>
            <a
              href={activeProvider.docsUrl}
              target="_blank"
              rel="noopener noreferrer"
              className="inline-flex items-center gap-1 font-sans text-micro font-bold uppercase tracking-wider text-primary hover:underline"
            >
              <span>Abrir painel</span>
              <ExternalLink className="w-3 h-3" />
            </a>
          </div>
          {activeProvider.recommended ? (
            <ol className="font-sans text-caption text-on-surface-variant space-y-0.5 list-decimal list-inside leading-relaxed">
              <li>Acesse o Google AI Studio (não exige cartão de crédito).</li>
              <li>Clique em <strong>Create API Key</strong> e copie a chave gerada.</li>
              <li>Cole abaixo e clique em <strong>Testar conexão</strong>.</li>
            </ol>
          ) : (
            <p className="font-sans text-caption text-on-surface-variant leading-relaxed">
              Gere uma chave no painel de desenvolvedor da {activeProvider.displayName} e cole abaixo.
            </p>
          )}
        </div>
      )}

      {/* Modelo */}
      <div className="space-y-2">
        <label className="font-sans text-micro font-bold text-on-surface-variant uppercase tracking-widest block">
          Modelo
        </label>
        <CustomSelect
          value={useCustomModel ? CUSTOM_MODEL_SENTINEL : model}
          onChange={(e) => handleModelSelectChange(e.target.value)}
          variant="parchment"
          options={modelOptions}
        />
        {useCustomModel && (
          <input
            type="text"
            value={customModel}
            maxLength={100}
            onChange={(e) => {
              setCustomModel(e.target.value);
              setTestFeedback(null);
            }}
            placeholder="Ex: gemini-2.5-flash ou gpt-4.1-mini"
            autoCapitalize="none"
            autoCorrect="off"
            spellCheck={false}
            className="w-full bg-surface-container border border-outline-variant text-on-surface font-mono text-xs px-3 py-2 focus:outline-none focus:border-primary rounded-none"
          />
        )}
      </div>

      {/* API Key */}
      <div className="space-y-1.5">
        <label className="font-sans text-micro font-bold text-on-surface-variant uppercase tracking-widest flex items-center gap-1.5">
          <KeyRound className="w-3.5 h-3.5 text-primary" />
          <span>Chave de API</span>
        </label>
        <div className="relative">
          <input
            type={showKey ? 'text' : 'password'}
            value={apiKey}
            maxLength={512}
            onChange={(e) => {
              setApiKey(e.target.value);
              setTestFeedback(null);
            }}
            placeholder="Cole sua chave de API aqui..."
            autoComplete="off"
            autoCapitalize="none"
            autoCorrect="off"
            spellCheck={false}
            className="w-full bg-surface-container border border-outline-variant text-on-surface font-mono text-xs pl-3 pr-10 py-2.5 focus:outline-none focus:border-primary rounded-none"
          />
          <button
            type="button"
            onClick={() => setShowKey((v) => !v)}
            aria-label={showKey ? 'Ocultar chave' : 'Mostrar chave'}
            className="absolute right-2.5 top-1/2 -translate-y-1/2 text-on-surface-variant hover:text-on-surface cursor-pointer p-1"
          >
            {showKey ? <EyeOff className="w-4 h-4" /> : <Eye className="w-4 h-4" />}
          </button>
        </div>
      </div>

      {/* Armazenamento local vs sessão */}
      <div className="flex items-center justify-between gap-3 pt-1">
        <div className="min-w-0">
          <span className="block font-sans text-xs font-semibold text-on-surface">
            Lembrar neste dispositivo
          </span>
          <span className="block font-sans text-caption text-on-surface-variant">
            {storageMode === 'local'
              ? 'Salva no navegador (localStorage) para uso contínuo.'
              : 'Mantida apenas nesta aba/sessão (ideal para PC compartilhado).'}
          </span>
        </div>
        <Toggle
          checked={storageMode === 'local'}
          onChange={(checked) => setStorageMode(checked ? 'local' : 'session')}
          size="md"
        />
      </div>

      {/* Aviso de privacidade */}
      <div className="flex items-start gap-2 p-2.5 bg-background/60 border border-outline-variant/30">
        <ShieldCheck className="w-4 h-4 text-primary shrink-0 mt-0.5" />
        <p className="font-sans text-caption text-on-surface-variant leading-relaxed">
          Sua chave fica salva <strong>apenas neste navegador</strong> e nunca é armazenada no banco de dados do Chronicles. Recomendamos configurar um limite de gasto no provedor.
        </p>
      </div>

      {/* Feedback de teste */}
      {testFeedback && (
        <div
          role="alert"
          className={`flex items-start gap-2 p-3 border font-sans text-xs leading-relaxed ${
            testFeedback.kind === 'success'
              ? 'bg-emerald-950/30 border-emerald-500/40 text-emerald-300'
              : 'bg-error/10 border-error/40 text-error'
          }`}
        >
          {testFeedback.kind === 'success' ? (
            <CheckCircle2 className="w-4 h-4 shrink-0 mt-0.5" />
          ) : (
            <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" />
          )}
          <span>{testFeedback.message}</span>
        </div>
      )}

      {/* Ações */}
      <div className="flex flex-wrap items-center gap-2 pt-1">
        <button
          type="button"
          onClick={handleTest}
          disabled={isTesting || !canSaveOrTest}
          className="flex-1 min-w-[140px] inline-flex items-center justify-center gap-1.5 bg-primary text-on-primary hover:bg-primary-container hover:text-on-primary-container font-sans text-micro font-bold py-2.5 px-3 tracking-wider uppercase transition-all cursor-pointer disabled:opacity-50 disabled:cursor-not-allowed"
        >
          {isTesting ? <Loader2 className="w-3.5 h-3.5 animate-spin" /> : <Sparkles className="w-3.5 h-3.5" />}
          <span>{isTesting ? 'Testando...' : 'Testar conexão'}</span>
        </button>

        <button
          type="button"
          onClick={handleSave}
          disabled={isTesting || !canSaveOrTest}
          className="inline-flex items-center justify-center gap-1.5 bg-surface-container hover:bg-primary-container border border-primary/40 hover:border-primary text-primary hover:text-on-surface font-sans text-micro font-bold py-2.5 px-4 tracking-wider uppercase transition-all cursor-pointer disabled:opacity-50 disabled:cursor-not-allowed"
        >
          <span>Salvar</span>
        </button>

        {isReady && (
          <button
            type="button"
            onClick={handleClear}
            disabled={isTesting}
            title="Remover chave salva deste navegador"
            className="inline-flex items-center justify-center gap-1 bg-error/10 hover:bg-error border border-error/40 text-error hover:text-on-error font-sans text-micro font-bold py-2.5 px-3 tracking-wider uppercase transition-all cursor-pointer disabled:opacity-50"
          >
            <Trash2 className="w-3.5 h-3.5" />
            <span className="hidden sm:inline">Remover</span>
          </button>
        )}
      </div>
    </section>
  );
}
