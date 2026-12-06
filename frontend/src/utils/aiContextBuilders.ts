import type { AiAssistMode, AiTargetType } from '../types/ai';

function cleanStr(val: unknown): string | undefined {
  const s = String(val ?? '').trim();
  return s.length > 0 ? s : undefined;
}

function compactObject(obj: Record<string, unknown>): Record<string, unknown> {
  const out: Record<string, unknown> = {};
  for (const [k, v] of Object.entries(obj)) {
    if (v === undefined || v === null) continue;
    if (typeof v === 'string' && v.trim().length === 0) continue;
    if (Array.isArray(v) && v.length === 0) continue;
    if (typeof v === 'object' && !Array.isArray(v) && Object.keys(v as Record<string, unknown>).length === 0) continue;
    out[k] = v;
  }
  return out;
}

export interface CharacterContextInput {
  name?: string;
  race?: string;
  class?: string;
  gender?: string;
  age?: string | number;
  height?: string;
  weight?: string;
  alignment?: string;
  level?: number;
  attributes?: Record<string, number>;
  skills?: Array<{ name?: string; total?: number; spentPoints?: number; value?: number }>;
  enhancements?: Array<{ name?: string; cost?: number } | string>;
  campaignName?: string;
}

export function buildCharacterBackgroundContext(
  input: CharacterContextInput,
  mode: AiAssistMode
): Record<string, unknown> {
  if (mode === 'IMPROVE') {
    return compactObject({
      nome: cleanStr(input.name),
      raca: cleanStr(input.race),
      classeOuConceito: cleanStr(input.class),
      alinhamento: cleanStr(input.alignment),
      campanha: cleanStr(input.campaignName),
    });
  }

  const topSkills = (input.skills ?? [])
    .filter((s) => cleanStr(s?.name))
    .map((s) => {
      const score = s.total ?? s.value ?? s.spentPoints;
      return score !== undefined ? `${cleanStr(s.name)} (${score})` : cleanStr(s.name)!;
    })
    .slice(0, 20);

  const enhancementNames = (input.enhancements ?? [])
    .map((e) => (typeof e === 'string' ? cleanStr(e) : cleanStr(e?.name)))
    .filter((x): x is string => Boolean(x))
    .slice(0, 20);

  return compactObject({
    nome: cleanStr(input.name),
    raca: cleanStr(input.race),
    classeOuKit: cleanStr(input.class),
    sexo: cleanStr(input.gender),
    idade: cleanStr(input.age),
    altura: cleanStr(input.height),
    peso: cleanStr(input.weight),
    alinhamento: cleanStr(input.alignment),
    nivel: input.level,
    campanha: cleanStr(input.campaignName),
    atributos: input.attributes,
    pericias: topSkills,
    aprimoramentos: enhancementNames,
  });
}

export function hasMinimalAiContext(
  targetType: AiTargetType,
  context: Record<string, unknown> | undefined
): boolean {
  if (!context) return false;
  const values = Object.values(context).filter((v) => {
    if (v === null || v === undefined) return false;
    if (typeof v === 'string') return v.trim().length > 0;
    if (Array.isArray(v)) return v.length > 0;
    if (typeof v === 'object') return Object.keys(v as Record<string, unknown>).length > 0;
    return true;
  });
  if (targetType === 'CHARACTER_BACKGROUND') {
    return Boolean(cleanStr(context.nome)) || values.length >= 2;
  }
  return values.length >= 1;
}
