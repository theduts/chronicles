import React, { useEffect, useMemo, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { motion } from 'motion/react';
import {
  AlertCircle,
  AlertTriangle,
  Check,
  ChevronDown,
  ChevronLeft,
  ChevronRight,
  ChevronUp,
  Loader2,
  RefreshCw,
  Settings,
  Sparkles,
  X,
} from 'lucide-react';
import { useAppStore } from '../../store/useAppStore';
import { useAiConfig } from '../../hooks/useAiAssistant';
import { extractAiErrorMessage, requestAiAssist } from '../../services/api/ai';
import { hasMinimalAiContext } from '../../utils/aiContextBuilders';
import {
  AI_MAX_IMPROVE_INPUT_CHARS,
  AI_MAX_INSTRUCTION_CHARS,
  type AiAssistMode,
  type AiStyle,
  type AiTargetType,
  type AiTextLength,
  type AiTone,
} from '../../types/ai';

export interface AiAssistModalProps {
  isOpen: boolean;
  onClose: () => void;
  targetType: AiTargetType;
  fieldLabel: string;
  maxChars: number;
  currentText: string;
  getContext: (mode: AiAssistMode) => Record<string, unknown>;
  onApply: (nextText: string) => void;
}

const LENGTH_OPTIONS: Array<{ value: AiTextLength; label: string }> = [
  { value: 'SHORT', label: 'Curto' },
  { value: 'MEDIUM', label: 'Médio' },
  { value: 'LONG', label: 'Longo' },
];

const TONE_OPTIONS: Array<{ value: AiTone; label: string }> = [
  { value: 'NEUTRAL', label: 'Neutro' },
  { value: 'DARK', label: 'Sombrio' },
  { value: 'EPIC', label: 'Épico' },
  { value: 'MYSTERIOUS', label: 'Misterioso' },
  { value: 'DRAMATIC', label: 'Dramático' },
  { value: 'LIGHT', label: 'Leve' },
];

const STYLE_OPTIONS: Array<{ value: AiStyle; label: string }> = [
  { value: 'NARRATIVE', label: 'Narrativo' },
  { value: 'DESCRIPTIVE', label: 'Descritivo' },
  { value: 'CONCISE', label: 'Objetivo' },
  { value: 'LITERARY', label: 'Literário' },
];

export default function AiAssistModal({
  isOpen,
  onClose,
  targetType,
  fieldLabel,
  maxChars,
  currentText,
  getContext,
  onApply,
}: AiAssistModalProps) {
  const { config, isReady, effectiveModel } = useAiConfig();
  const openSettings = useAppStore((s) => s.openSettings);

  const trimmedInitial = String(currentText ?? '').trim();
  const improveTooLong = trimmedInitial.length > AI_MAX_IMPROVE_INPUT_CHARS;
  const canImprove = trimmedInitial.length > 0 && !improveTooLong;

  const [mode, setMode] = useState<AiAssistMode>(canImprove ? 'IMPROVE' : 'GENERATE');
  const [length, setLength] = useState<AiTextLength>('MEDIUM');
  const [tone, setTone] = useState<AiTone>('NEUTRAL');
  const [style, setStyle] = useState<AiStyle>('NARRATIVE');
  const [instruction, setInstruction] = useState('');

  // Histórico em memória desta sessão da modal
  const [history, setHistory] = useState<string[]>([]);
  const [historyIndex, setHistoryIndex] = useState(-1);
  const [draftText, setDraftText] = useState('');
  const [compareOriginal, setCompareOriginal] = useState(false);

  const [isGenerating, setIsGenerating] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [mobileControlsExpanded, setMobileControlsExpanded] = useState(true);

  const abortRef = useRef<AbortController | null>(null);

  // Reinicializa estado ao abrir a modal
  useEffect(() => {
    if (!isOpen) return;
    const initialMode: AiAssistMode =
      String(currentText ?? '').trim().length > 0 &&
      String(currentText ?? '').trim().length <= AI_MAX_IMPROVE_INPUT_CHARS
        ? 'IMPROVE'
        : 'GENERATE';
    setMode(initialMode);
    setLength('MEDIUM');
    setTone('NEUTRAL');
    setStyle('NARRATIVE');
    setInstruction('');
    setHistory([]);
    setHistoryIndex(-1);
    setDraftText('');
    setCompareOriginal(false);
    setErrorMessage(null);
    setMobileControlsExpanded(true);
  }, [isOpen, currentText]);

  // Cancela requisição em voo ao fechar
  useEffect(() => {
    if (!isOpen && abortRef.current) {
      abortRef.current.abort();
      abortRef.current = null;
      setIsGenerating(false);
    }
  }, [isOpen]);

  // Preserva overflow anterior do body e captura ESC na fase capture para nunca fechar a modal pai
  useEffect(() => {
    if (!isOpen) return;
    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';

    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        e.preventDefault();
        e.stopImmediatePropagation();
        if (abortRef.current) {
          abortRef.current.abort();
          abortRef.current = null;
          setIsGenerating(false);
        }
        onClose();
      }
    };

    window.addEventListener('keydown', handleKeyDown, { capture: true });
    return () => {
      window.removeEventListener('keydown', handleKeyDown, { capture: true });
      document.body.style.overflow = previousOverflow;
    };
  }, [isOpen, onClose]);

  const contextForMode = useMemo(() => {
    if (!isOpen) return {};
    return getContext(mode);
  }, [isOpen, getContext, mode]);

  const showEmptyContextHint = mode === 'GENERATE' && !hasMinimalAiContext(targetType, contextForMode);

  if (!isOpen || typeof document === 'undefined') {
    return null;
  }

  const handleGenerate = async () => {
    if (!config || !isReady) return;
    if (mode === 'IMPROVE' && !canImprove) return;

    if (abortRef.current) {
      abortRef.current.abort();
    }
    const controller = new AbortController();
    abortRef.current = controller;

    setIsGenerating(true);
    setErrorMessage(null);
    setCompareOriginal(false);

    try {
      const result = await requestAiAssist(
        {
          provider: config.provider,
          model: effectiveModel,
          targetType,
          mode,
          length,
          tone,
          style,
          currentText: mode === 'IMPROVE' ? currentText : undefined,
          instruction: instruction.trim() || undefined,
          context: contextForMode,
        },
        config.apiKey,
        controller.signal
      );

      setHistory((prev) => {
        const next = [...prev.slice(0, historyIndex + 1), result.text];
        setHistoryIndex(next.length - 1);
        return next;
      });
      setDraftText(result.text);
      setMobileControlsExpanded(false);
    } catch (err) {
      const msg = extractAiErrorMessage(err);
      if (msg !== 'Geração cancelada.') {
        setErrorMessage(msg);
      }
    } finally {
      if (abortRef.current === controller) {
        abortRef.current = null;
      }
      setIsGenerating(false);
    }
  };

  const handleCancelGeneration = () => {
    if (abortRef.current) {
      abortRef.current.abort();
      abortRef.current = null;
    }
    setIsGenerating(false);
  };

  const handleStepHistory = (delta: -1 | 1) => {
    const nextIdx = historyIndex + delta;
    if (nextIdx < 0 || nextIdx >= history.length) return;
    setHistoryIndex(nextIdx);
    setDraftText(history[nextIdx]);
    setCompareOriginal(false);
  };

  const hasResult = draftText.trim().length > 0;
  const exceedsMaxChars = draftText.length > maxChars;
  const canApply = hasResult && !exceedsMaxChars && !isGenerating;

  const handleApply = () => {
    if (!canApply) return;
    onApply(draftText);
    onClose();
  };

  // Modal leve de onboarding BYOK quando ainda não há chave configurada
  if (!isReady) {
    return createPortal(
      <div
        className="fixed inset-0 bg-black/75 backdrop-blur-sm z-[1300] flex items-center justify-center p-4"
        onClick={(e) => {
          e.stopPropagation();
          if (e.target === e.currentTarget) onClose();
        }}
      >
        <motion.div
          initial={{ opacity: 0, scale: 0.96, y: 12 }}
          animate={{ opacity: 1, scale: 1, y: 0 }}
          onClick={(e) => e.stopPropagation()}
          className="bg-surface-container border border-outline-variant max-w-md w-full p-6 space-y-5 shadow-2xl parchment-texture"
        >
          <div className="flex items-start justify-between gap-3 border-b border-outline-variant/60 pb-3">
            <div className="flex items-center gap-2">
              <Sparkles className="w-5 h-5 text-primary shrink-0" />
              <h3 className="font-serif text-lg text-on-surface uppercase tracking-wider">
                Assistente AI (BYOK)
              </h3>
            </div>
            <button
              type="button"
              onClick={onClose}
              aria-label="Fechar"
              className="text-on-surface-variant hover:text-on-surface cursor-pointer p-1"
            >
              <X className="w-5 h-5" />
            </button>
          </div>

          <div className="space-y-3 font-sans text-xs text-on-surface-variant leading-relaxed">
            <p>
              Para gerar ou melhorar <strong>{fieldLabel}</strong>, configure sua própria chave de API nas configurações do Chronicles.
            </p>
            <p>
              A chave fica salva <strong>apenas no seu navegador</strong> (nunca no nosso servidor). O <strong>Google Gemini</strong> possui plano gratuito sem cartão de crédito.
            </p>
          </div>

          <div className="flex flex-col sm:flex-row gap-2 pt-2">
            <button
              type="button"
              onClick={onClose}
              className="flex-1 py-2.5 px-4 border border-outline-variant text-on-surface-variant hover:text-on-surface font-sans text-micro font-bold uppercase tracking-wider cursor-pointer transition-colors"
            >
              Agora não
            </button>
            <button
              type="button"
              onClick={() => {
                onClose();
                openSettings('ai');
              }}
              className="flex-1 py-2.5 px-4 bg-primary text-on-primary hover:bg-primary-container hover:text-on-primary-container font-sans text-micro font-bold uppercase tracking-wider cursor-pointer inline-flex items-center justify-center gap-1.5 transition-colors"
            >
              <Settings className="w-3.5 h-3.5" />
              <span>Abrir Configurações de IA</span>
            </button>
          </div>
        </motion.div>
      </div>,
      document.body
    );
  }

  const controlsBlock = (
    <div className="space-y-4 font-sans text-xs">
      {/* Modo */}
      <div className="space-y-1.5">
        <label className="font-sans text-micro font-bold text-on-surface-variant uppercase tracking-widest block">
          Modo
        </label>
        <div className="grid grid-cols-2 gap-1.5">
          <button
            type="button"
            onClick={() => setMode('GENERATE')}
            className={`py-2 px-2.5 border font-sans text-micro font-bold uppercase tracking-wider transition-all cursor-pointer ${
              mode === 'GENERATE'
                ? 'bg-primary/15 border-primary text-primary'
                : 'bg-surface-container border-outline-variant/60 text-on-surface-variant hover:text-on-surface'
            }`}
          >
            Gerar do zero
          </button>
          <button
            type="button"
            disabled={!canImprove}
            onClick={() => canImprove && setMode('IMPROVE')}
            className={`py-2 px-2.5 border font-sans text-micro font-bold uppercase tracking-wider transition-all ${
              !canImprove
                ? 'opacity-45 cursor-not-allowed bg-surface-container border-outline-variant/40 text-on-surface-variant'
                : mode === 'IMPROVE'
                  ? 'bg-primary/15 border-primary text-primary cursor-pointer'
                  : 'bg-surface-container border-outline-variant/60 text-on-surface-variant hover:text-on-surface cursor-pointer'
            }`}
          >
            Melhorar texto
          </button>
        </div>
        {improveTooLong && (
          <p className="font-sans text-caption text-amber-400 leading-snug">
            O texto atual ultrapassa {AI_MAX_IMPROVE_INPUT_CHARS.toLocaleString('pt-BR')} caracteres (limite para melhoria direta). Use <strong>Gerar do zero</strong> ou reduza o texto no campo.
          </p>
        )}
      </div>

      {/* Tamanho */}
      <div className="space-y-1.5">
        <div className="flex items-center justify-between gap-2">
          <label className="font-sans text-micro font-bold text-on-surface-variant uppercase tracking-widest">
            Tamanho
          </label>
          <span className="font-mono text-micro text-on-surface-variant/80">
            Teto: {maxChars.toLocaleString('pt-BR')} chars
          </span>
        </div>
        <div className="grid grid-cols-3 gap-1.5">
          {LENGTH_OPTIONS.map((opt) => (
            <button
              key={opt.value}
              type="button"
              onClick={() => setLength(opt.value)}
              className={`py-1.5 px-2 border font-sans text-micro font-bold uppercase tracking-wider transition-all cursor-pointer ${
                length === opt.value
                  ? 'bg-primary/15 border-primary text-primary'
                  : 'bg-surface-container border-outline-variant/60 text-on-surface-variant hover:text-on-surface'
              }`}
            >
              {opt.label}
            </button>
          ))}
        </div>
      </div>

      {/* Tom */}
      <div className="space-y-1.5">
        <label className="font-sans text-micro font-bold text-on-surface-variant uppercase tracking-widest block">
          Tom
        </label>
        <div className="grid grid-cols-3 gap-1.5">
          {TONE_OPTIONS.map((opt) => (
            <button
              key={opt.value}
              type="button"
              onClick={() => setTone(opt.value)}
              className={`py-1.5 px-2 border font-sans text-micro font-bold uppercase tracking-wider transition-all cursor-pointer truncate ${
                tone === opt.value
                  ? 'bg-primary/15 border-primary text-primary'
                  : 'bg-surface-container border-outline-variant/60 text-on-surface-variant hover:text-on-surface'
              }`}
            >
              {opt.label}
            </button>
          ))}
        </div>
      </div>

      {/* Estilo */}
      <div className="space-y-1.5">
        <label className="font-sans text-micro font-bold text-on-surface-variant uppercase tracking-widest block">
          Estilo
        </label>
        <div className="grid grid-cols-2 gap-1.5">
          {STYLE_OPTIONS.map((opt) => (
            <button
              key={opt.value}
              type="button"
              onClick={() => setStyle(opt.value)}
              className={`py-1.5 px-2 border font-sans text-micro font-bold uppercase tracking-wider transition-all cursor-pointer ${
                style === opt.value
                  ? 'bg-primary/15 border-primary text-primary'
                  : 'bg-surface-container border-outline-variant/60 text-on-surface-variant hover:text-on-surface'
              }`}
            >
              {opt.label}
            </button>
          ))}
        </div>
      </div>

      {/* Instrução opcional */}
      <div className="space-y-1">
        <div className="flex items-center justify-between gap-2">
          <label className="font-sans text-micro font-bold text-on-surface-variant uppercase tracking-widest">
            Instrução extra (opcional)
          </label>
          <span className="font-mono text-micro text-on-surface-variant/70">
            {instruction.length}/{AI_MAX_INSTRUCTION_CHARS}
          </span>
        </div>
        <textarea
          rows={2}
          maxLength={AI_MAX_INSTRUCTION_CHARS}
          value={instruction}
          onChange={(e) => setInstruction(e.target.value)}
          placeholder="Ex: foco na infância, mencione uma dívida antiga..."
          className="w-full bg-surface-container border border-outline-variant text-on-surface font-sans text-xs px-3 py-2 focus:outline-none focus:border-primary resize-none rounded-none"
        />
      </div>

      {showEmptyContextHint && (
        <div className="flex items-start gap-2 p-2.5 bg-amber-950/25 border border-amber-500/35 text-amber-300">
          <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5" />
          <p className="font-sans text-caption leading-snug">
            Poucos dados preenchidos neste formulário. Você pode gerar agora ou preencher nome e atributos para um texto mais fiel.
          </p>
        </div>
      )}

      {/* Botão principal de geração */}
      <div className="pt-1">
        {isGenerating ? (
          <button
            type="button"
            onClick={handleCancelGeneration}
            className="w-full py-2.5 px-4 bg-error/15 hover:bg-error border border-error/50 text-error hover:text-on-error font-sans text-xs font-bold uppercase tracking-wider inline-flex items-center justify-center gap-2 cursor-pointer transition-colors"
          >
            <Loader2 className="w-4 h-4 animate-spin" />
            <span>Cancelar geração</span>
          </button>
        ) : (
          <button
            type="button"
            onClick={handleGenerate}
            className="w-full py-2.5 px-4 bg-primary text-on-primary hover:bg-primary-container hover:text-on-primary-container font-sans text-xs font-bold uppercase tracking-wider inline-flex items-center justify-center gap-2 cursor-pointer transition-colors"
          >
            {hasResult ? <RefreshCw className="w-4 h-4" /> : <Sparkles className="w-4 h-4" />}
            <span>
              {hasResult
                ? 'Tentar novamente'
                : mode === 'IMPROVE'
                  ? 'Melhorar com IA'
                  : 'Gerar com IA'}
            </span>
          </button>
        )}
      </div>

      {/* Rodapé provedor ativo */}
      <div className="flex items-center justify-between gap-2 pt-2 border-t border-outline-variant/30">
        <span className="font-mono text-micro text-on-surface-variant truncate">
          {config?.provider} • {effectiveModel}
        </span>
        <button
          type="button"
          onClick={() => openSettings('ai')}
          className="font-sans text-micro font-bold uppercase tracking-wider text-primary hover:underline shrink-0 cursor-pointer"
        >
          Trocar
        </button>
      </div>
    </div>
  );

  const previewCardContent = (
    <div className="flex-1 flex flex-col min-h-0">
      {/* Barra superior do preview */}
      <div className="flex flex-wrap items-center justify-between gap-2 px-4 sm:px-6 py-3 border-b border-outline-variant/40 bg-surface-container-low shrink-0">
        <div className="min-w-0">
          <span className="block font-mono text-micro uppercase tracking-widest text-primary font-bold">
            {mode === 'IMPROVE' ? 'Melhoria assistida' : 'Criação assistida'}
          </span>
          <h4 className="font-serif text-base sm:text-lg text-on-surface font-semibold truncate">
            {fieldLabel}
          </h4>
        </div>

        <div className="flex items-center gap-2 shrink-0">
          {history.length > 1 && (
            <div className="inline-flex items-center border border-outline-variant/60 bg-surface-container">
              <button
                type="button"
                disabled={historyIndex <= 0}
                onClick={() => handleStepHistory(-1)}
                title="Versão anterior"
                aria-label="Versão anterior"
                className="p-1.5 text-on-surface-variant hover:text-on-surface disabled:opacity-35 cursor-pointer disabled:cursor-not-allowed"
              >
                <ChevronLeft className="w-3.5 h-3.5" />
              </button>
              <span className="px-1.5 font-mono text-micro text-on-surface-variant">
                {historyIndex + 1}/{history.length}
              </span>
              <button
                type="button"
                disabled={historyIndex >= history.length - 1}
                onClick={() => handleStepHistory(1)}
                title="Próxima versão"
                aria-label="Próxima versão"
                className="p-1.5 text-on-surface-variant hover:text-on-surface disabled:opacity-35 cursor-pointer disabled:cursor-not-allowed"
              >
                <ChevronRight className="w-3.5 h-3.5" />
              </button>
            </div>
          )}

          {trimmedInitial.length > 0 && hasResult && (
            <button
              type="button"
              onClick={() => setCompareOriginal((v) => !v)}
              className="px-2.5 py-1 border border-outline-variant/60 bg-surface-container hover:border-primary text-on-surface-variant hover:text-on-surface font-sans text-micro font-bold uppercase tracking-wider cursor-pointer transition-colors"
            >
              {compareOriginal ? 'Ver sugestão' : 'Ver original'}
            </button>
          )}

          <span
            className={`font-mono text-micro font-bold ${
              exceedsMaxChars ? 'text-error' : 'text-on-surface-variant'
            }`}
          >
            {draftText.length.toLocaleString('pt-BR')} / {maxChars.toLocaleString('pt-BR')}
          </span>
        </div>
      </div>

      {/* Erro inline */}
      {errorMessage && (
        <div
          role="alert"
          className="mx-4 sm:mx-6 mt-3 flex items-start gap-2 p-3 bg-error/10 border border-error/40 text-error font-sans text-xs"
        >
          <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" />
          <span>{errorMessage}</span>
        </div>
      )}

      {/* Alerta se passou do teto de caracteres */}
      {exceedsMaxChars && (
        <div
          role="alert"
          className="mx-4 sm:mx-6 mt-3 flex items-start gap-2 p-3 bg-error/10 border border-error/40 text-error font-sans text-xs"
        >
          <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5" />
          <span>
            O texto gerado excede o limite de {maxChars.toLocaleString('pt-BR')} caracteres deste campo. Edite abaixo ou tente gerar com tamanho menor antes de aplicar.
          </span>
        </div>
      )}

      {/* Área central de leitura / edição ao vivo */}
      <div className="flex-1 min-h-[240px] p-4 sm:p-6 flex flex-col overflow-y-auto custom-scrollbar">
        {isGenerating ? (
          <div className="flex-1 flex flex-col items-center justify-center gap-3 text-center py-12">
            <Loader2 className="w-7 h-7 text-primary animate-spin" />
            <p className="font-serif text-base text-on-surface">
              Consultando os arquivos arcanos...
            </p>
            <p className="font-sans text-xs text-on-surface-variant max-w-xs">
              Gerando texto em português puro calibrado para até {maxChars.toLocaleString('pt-BR')} caracteres.
            </p>
          </div>
        ) : compareOriginal ? (
          <div className="flex-1 bg-surface-container-low border border-outline-variant/40 p-4 overflow-y-auto custom-scrollbar">
            <span className="block font-sans text-micro font-bold uppercase tracking-widest text-on-surface-variant mb-2">
              Texto original (somente leitura)
            </span>
            <p className="font-serif text-sm sm:text-base leading-relaxed text-on-surface whitespace-pre-wrap">
              {currentText}
            </p>
          </div>
        ) : hasResult ? (
          <textarea
            value={draftText}
            onChange={(e) => setDraftText(e.target.value)}
            placeholder="O texto gerado aparecerá aqui para revisão..."
            className={`w-full flex-1 min-h-[240px] bg-surface-container-low border ${
              exceedsMaxChars ? 'border-error' : 'border-outline-variant/50'
            } p-4 font-serif text-sm sm:text-base leading-relaxed text-on-surface focus:outline-none focus:border-primary resize-none custom-scrollbar rounded-none`}
          />
        ) : (
          <div className="flex-1 flex flex-col items-center justify-center gap-2 text-center py-10 px-4 border border-dashed border-outline-variant/50 bg-surface-container-low/50">
            <Sparkles className="w-6 h-6 text-primary/80" />
            <p className="font-serif text-base text-on-surface">
              Pronto para escrever
            </p>
            <p className="font-sans text-xs text-on-surface-variant max-w-sm leading-relaxed">
              Ajuste o modo, tamanho, tom e estilo e clique em{' '}
              <strong>{mode === 'IMPROVE' ? 'Melhorar com IA' : 'Gerar com IA'}</strong>. Você sempre revisa o resultado antes de aplicar ao campo.
            </p>
          </div>
        )}
      </div>
    </div>
  );

  return createPortal(
    <div
      className="fixed inset-0 bg-black/80 backdrop-blur-sm z-[1300] flex items-center justify-center md:justify-start"
      onClick={(e) => {
        e.stopPropagation();
        if (e.target === e.currentTarget && !isGenerating) {
          onClose();
        }
      }}
    >
      {/* DESKTOP (md+): Split-View padrão Edição de Crônicas (Drawer fixo à esquerda + Cartão central) */}
      <div
        className="hidden md:flex w-full h-full items-center"
        onClick={(e) => {
          e.stopPropagation();
          if (e.target === e.currentTarget && !isGenerating) {
            onClose();
          }
        }}
      >
        <motion.aside
          initial={{ x: -360, opacity: 0.5 }}
          animate={{ x: 0, opacity: 1 }}
          transition={{ duration: 0.22, ease: [0.16, 1, 0.3, 1] }}
          onClick={(e) => e.stopPropagation()}
          className="w-[340px] lg:w-[370px] h-full bg-surface-container border-r border-outline-variant flex flex-col shadow-2xl parchment-texture shrink-0"
        >
          {/* Header do Drawer */}
          <div className="flex items-center justify-between gap-2 px-5 py-4 border-b border-outline-variant/60 shrink-0">
            <div className="flex items-center gap-2 min-w-0">
              <Sparkles className="w-4 h-4 text-primary shrink-0" />
              <div className="min-w-0">
                <h3 className="font-serif text-base text-on-surface font-semibold truncate">
                  Assistente AI
                </h3>
                <span className="block font-sans text-micro text-on-surface-variant truncate">
                  Visualização ao vivo à direita
                </span>
              </div>
            </div>
            <div className="flex items-center gap-1.5 shrink-0">
              <button
                type="button"
                onClick={onClose}
                className="px-2.5 py-1.5 font-sans text-micro font-bold uppercase tracking-wider text-on-surface-variant hover:text-on-surface cursor-pointer transition-colors"
              >
                Cancelar
              </button>
              <button
                type="button"
                disabled={!canApply}
                onClick={handleApply}
                className="inline-flex items-center gap-1 px-3 py-1.5 bg-primary text-on-primary hover:bg-primary-container hover:text-on-primary-container font-sans text-micro font-bold uppercase tracking-wider cursor-pointer disabled:opacity-40 disabled:cursor-not-allowed transition-colors"
              >
                <Check className="w-3.5 h-3.5" />
                <span>Aplicar</span>
              </button>
            </div>
          </div>

          {/* Controles roláveis */}
          <div className="flex-1 overflow-y-auto custom-scrollbar p-5">
            {controlsBlock}
          </div>
        </motion.aside>

        {/* Área central do texto completo */}
        <div
          className="flex-1 h-full flex items-center justify-center p-6 lg:p-10 min-w-0"
          onClick={(e) => {
            if (e.target === e.currentTarget && !isGenerating) {
              onClose();
            }
          }}
        >
          <motion.div
            initial={{ scale: 0.96, opacity: 0 }}
            animate={{ scale: 1, opacity: 1 }}
            transition={{ duration: 0.2 }}
            onClick={(e) => e.stopPropagation()}
            className="bg-surface-container border border-outline-variant w-full max-w-3xl h-[82vh] flex flex-col shadow-2xl parchment-texture overflow-hidden"
          >
            {previewCardContent}
          </motion.div>
        </div>
      </div>

      {/* MOBILE (< md): Cartão vertical único (sem drawer lateral, padrão mobile de Crônicas) */}
      <motion.div
        initial={{ opacity: 0, y: 16 }}
        animate={{ opacity: 1, y: 0 }}
        onClick={(e) => e.stopPropagation()}
        className="md:hidden w-[calc(100%-1.5rem)] max-h-[92vh] bg-surface-container border border-outline-variant flex flex-col shadow-2xl parchment-texture overflow-hidden"
      >
        {/* Cabeçalho fixo mobile */}
        <div className="flex items-center justify-between gap-2 px-4 py-3 border-b border-outline-variant/60 shrink-0">
          <div className="flex items-center gap-2 min-w-0">
            <Sparkles className="w-4 h-4 text-primary shrink-0" />
            <h3 className="font-serif text-base text-on-surface font-semibold truncate">
              Assistente AI
            </h3>
          </div>
          <div className="flex items-center gap-1.5 shrink-0">
            <button
              type="button"
              disabled={!canApply}
              onClick={handleApply}
              className="inline-flex items-center gap-1 px-3 py-1.5 bg-primary text-on-primary font-sans text-micro font-bold uppercase tracking-wider cursor-pointer disabled:opacity-40"
            >
              <Check className="w-3.5 h-3.5" />
              <span>Aplicar</span>
            </button>
            <button
              type="button"
              onClick={onClose}
              aria-label="Fechar"
              className="p-1.5 border border-outline-variant/60 text-on-surface-variant hover:text-on-surface cursor-pointer"
            >
              <X className="w-4 h-4" />
            </button>
          </div>
        </div>

        {/* Corpo rolável único: controles inline recolhíveis + preview editável */}
        <div className="flex-1 overflow-y-auto custom-scrollbar flex flex-col min-h-0">
          <div className="border-b border-outline-variant/40 bg-surface-container-low/60 shrink-0">
            <button
              type="button"
              onClick={() => setMobileControlsExpanded((v) => !v)}
              className="w-full flex items-center justify-between px-4 py-2.5 font-sans text-micro font-bold uppercase tracking-widest text-on-surface-variant cursor-pointer"
            >
              <span>Opções de Geração</span>
              {mobileControlsExpanded ? (
                <ChevronUp className="w-4 h-4 text-primary" />
              ) : (
                <ChevronDown className="w-4 h-4 text-primary" />
              )}
            </button>
            {mobileControlsExpanded && <div className="px-4 pb-4">{controlsBlock}</div>}
          </div>

          {previewCardContent}
        </div>
      </motion.div>
    </div>,
    document.body
  );
}
