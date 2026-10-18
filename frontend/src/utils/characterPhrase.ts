export type PhrasePart = { kind: 'name' | 'text'; value: string };

const MAX_NAMES = 3;

/**
 * Frase "X, Y e Z ficarão sem campanha" (D-12, D-13).
 * Nomes em ordem alfabética pt-BR, no máximo 3, e "mais N personagem(ns)" para o resto.
 * Retorna null quando não há nomes (a frase deve ser omitida).
 */
export function characterPhraseParts(names: string[]): PhrasePart[] | null {
  const cleaned = names.map((n) => n.trim()).filter((n) => n.length > 0);
  if (cleaned.length === 0) return null;

  const sorted = [...cleaned].sort((a, b) => a.localeCompare(b, 'pt-BR'));
  const shown = sorted.slice(0, MAX_NAMES);
  const extra = sorted.length - shown.length;

  const items = [...shown];
  if (extra > 0) {
    items.push(extra === 1 ? 'mais 1 personagem' : `mais ${extra} personagens`);
  }

  const formatter = new Intl.ListFormat('pt-BR', { style: 'long', type: 'conjunction' });
  // Os elementos vêm na ordem de `items`: os primeiros são nomes reais, o último pode ser "mais N".
  let elementIndex = 0;
  const parts: PhrasePart[] = formatter.formatToParts(items).map((part) => {
    if (part.type !== 'element') return { kind: 'text', value: part.value };
    const isName = elementIndex < shown.length;
    elementIndex += 1;
    return { kind: isName ? 'name' : 'text', value: part.value };
  });

  parts.push({ kind: 'text', value: cleaned.length === 1 ? ' ficará sem campanha' : ' ficarão sem campanha' });
  return parts;
}

export function characterPhraseText(names: string[]): string | null {
  const parts = characterPhraseParts(names);
  if (!parts) return null;
  return parts.map((p) => p.value).join('');
}
