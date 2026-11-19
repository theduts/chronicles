/**
 * Constantes e utilitários de limites de texto livre.
 * Espelham exatamente os valores de backend com.chronicles.validation.TextLimits.
 * Se alterar aqui, altere no backend e vice-versa.
 */
export const TEXT_LIMITS = {
  CODE: 20,
  SHORT: 50,
  REWARD_ITEM: 100,
  NOTE_TITLE: 200,
  DESCRIPTION: 300,
  FEEDBACK: 2000,
  LINK: 2048,
  NOTE_CONTENT: 10000,
  LONG: 50000,
} as const;

export function formatLimit(n: number): string {
  return new Intl.NumberFormat('pt-BR').format(n);
}

export function limitReachedLabel(n: number): string {
  return `Limite atingido (${formatLimit(n)})`;
}

export function wouldExceed(currentLength: number, insertedLength: number, limit: number): boolean {
  return currentLength + insertedLength > limit;
}
