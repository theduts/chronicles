import React, { useMemo } from 'react';

interface PasswordStrengthMeterProps {
  password: string;
}

type StrengthLevel = 0 | 1 | 2 | 3 | 4;

interface StrengthAssessment {
  level: StrengthLevel;
  label: string;
  tip: string;
}

const SEQUENTIAL_PATTERNS = [
  '012',
  '123',
  '234',
  '345',
  '456',
  '567',
  '678',
  '789',
  'abc',
  'bcd',
  'cde',
  'qwe',
  'wer',
  'asd',
  'zxc',
  'qwerty',
];

function assessPasswordStrength(password: string): StrengthAssessment {
  if (!password) {
    return { level: 0, label: '', tip: '' };
  }

  let score = 0;

  // Comprimento tem o maior peso (alinhado ao NIST SP 800-63B)
  if (password.length >= 8) score += 2;
  if (password.length >= 12) score += 2;
  if (password.length >= 16) score += 1;

  // Variedade de tipos de caractere (sugestivo). Classes Unicode: letras acentuadas contam como letras.
  const hasLower = /\p{Ll}/u.test(password);
  const hasUpper = /\p{Lu}/u.test(password);
  const hasDigit = /\p{N}/u.test(password);
  const hasSymbol = /[^\p{L}\p{N}]/u.test(password);
  const variety = [hasLower, hasUpper, hasDigit, hasSymbol].filter(Boolean).length;

  if (variety >= 2) score += 1;
  if (variety >= 3) score += 1;
  if (variety >= 4) score += 1;

  // Penalidade para repetições ou sequências óbvias
  const lower = password.toLowerCase();
  if (/(.)\1{2,}/.test(password)) {
    score -= 1;
  }
  if (SEQUENTIAL_PATTERNS.some((seq) => lower.includes(seq))) {
    score -= 1;
  }

  if (password.length < 8 || score <= 2) {
    return {
      level: 1,
      label: 'Fraca',
      tip:
        password.length < 8
          ? 'Use ao menos 8 caracteres.'
          : 'Tente uma frase mais longa ou misture letras, números e símbolos.',
    };
  }
  if (score <= 4) {
    return {
      level: 2,
      label: 'Razoável',
      tip: 'Adicionar mais caracteres ou variedade deixa a senha mais resistente.',
    };
  }
  if (score <= 6) {
    return {
      level: 3,
      label: 'Boa',
      tip: 'Boa combinação. Uma frase ainda mais longa oferece proteção extra.',
    };
  }
  return {
    level: 4,
    label: 'Forte',
    tip: 'Ótima escolha de senha.',
  };
}

const BAR_COLORS: Record<Exclude<StrengthLevel, 0>, string> = {
  1: 'bg-red-500 dark:bg-red-400',
  2: 'bg-amber-500 dark:bg-amber-400',
  3: 'bg-emerald-500 dark:bg-emerald-400',
  4: 'bg-green-600 dark:bg-green-400',
};

const LABEL_COLORS: Record<Exclude<StrengthLevel, 0>, string> = {
  1: 'text-red-600 dark:text-red-400',
  2: 'text-amber-600 dark:text-amber-400',
  3: 'text-emerald-600 dark:text-emerald-400',
  4: 'text-green-700 dark:text-green-400',
};

/**
 * Indicador visual de força de senha (apenas sugestivo — a validação autoritativa é a do backend).
 */
export const PasswordStrengthMeter: React.FC<PasswordStrengthMeterProps> = ({ password }) => {
  const assessment = useMemo(() => assessPasswordStrength(password), [password]);

  // Região anunciada pelo leitor de tela: sempre montada (o primeiro conteúdo de uma região recém-criada
  // costuma não ser anunciado) e só com o nível, que muda poucas vezes; barra e dica ficam fora dela para
  // não gerar um anúncio a cada tecla.
  const liveRegion = (
    <span className="sr-only" aria-live="polite" aria-atomic="true">
      {assessment.level === 0 ? '' : `Força da senha: ${assessment.label}`}
    </span>
  );

  if (assessment.level === 0) {
    return liveRegion;
  }

  const activeColor = BAR_COLORS[assessment.level];
  const labelColor = LABEL_COLORS[assessment.level];

  return (
    <div className="space-y-1.5 pt-1">
      {liveRegion}
      <div className="grid grid-cols-4 gap-1.5" role="progressbar" aria-valuenow={assessment.level} aria-valuemin={1} aria-valuemax={4} aria-label="Força da senha">
        {[1, 2, 3, 4].map((segment) => (
          <div
            key={segment}
            className={`h-1 rounded-full transition-colors duration-200 ${
              segment <= assessment.level ? activeColor : 'bg-outline-variant/30'
            }`}
          />
        ))}
      </div>
      <div className="flex flex-wrap items-baseline justify-between gap-x-2 gap-y-0.5 font-sans">
        <span className={`text-caption font-bold uppercase tracking-wider ${labelColor}`}>
          Força: {assessment.label}
        </span>
        <span className="text-caption text-on-surface-variant">
          {assessment.tip}
        </span>
      </div>
    </div>
  );
};

export default PasswordStrengthMeter;
