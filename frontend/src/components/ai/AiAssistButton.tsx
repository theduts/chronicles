import React, { useState } from 'react';
import { Sparkles } from 'lucide-react';
import AiAssistModal from './AiAssistModal';
import { useAiConfig } from '../../hooks/useAiAssistant';
import type { AiAssistMode, AiTargetType } from '../../types/ai';

export interface AiAssistButtonProps {
  targetType: AiTargetType;
  fieldLabel: string;
  maxChars: number;
  currentText: string;
  getContext: (mode: AiAssistMode) => Record<string, unknown>;
  onApply: (nextText: string) => void;
  disabled?: boolean;
  compact?: boolean;
}

export default function AiAssistButton({
  targetType,
  fieldLabel,
  maxChars,
  currentText,
  getContext,
  onApply,
  disabled = false,
  compact = false,
}: AiAssistButtonProps) {
  const [isOpen, setIsOpen] = useState(false);
  const { isReady } = useAiConfig();

  const hasText = String(currentText ?? '').trim().length > 0;
  const title = !isReady
    ? 'Configurar Assistente AI (BYOK)'
    : hasText
      ? 'Melhorar ou recriar texto com IA'
      : 'Gerar texto com IA';

  return (
    <>
      <button
        type="button"
        disabled={disabled}
        onClick={(e) => {
          e.preventDefault();
          e.stopPropagation();
          setIsOpen(true);
        }}
        title={title}
        aria-label={title}
        className={`inline-flex items-center justify-center gap-1 border transition-all cursor-pointer active:scale-95 disabled:opacity-40 disabled:cursor-not-allowed ${
          compact ? 'px-1.5 py-1' : 'px-2 py-1'
        } ${
          isReady
            ? 'border-primary/40 bg-primary/10 hover:bg-primary/20 text-primary hover:border-primary'
            : 'border-outline-variant/60 bg-surface-container hover:border-primary/50 text-on-surface-variant hover:text-primary'
        }`}
      >
        <Sparkles className="w-3.5 h-3.5 shrink-0" />
        {!compact && (
          <span className="font-sans text-micro font-bold uppercase tracking-wider">
            {hasText ? 'IA' : 'Gerar IA'}
          </span>
        )}
      </button>

      <AiAssistModal
        isOpen={isOpen}
        onClose={() => setIsOpen(false)}
        targetType={targetType}
        fieldLabel={fieldLabel}
        maxChars={maxChars}
        currentText={currentText}
        getContext={getContext}
        onApply={onApply}
      />
    </>
  );
}
