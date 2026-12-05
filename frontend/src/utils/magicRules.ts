// Regras de magia, Pontos de Fé e Poderes Mágicos.
// Fonte das decisões: decisions/magia_fe_reestruturação.md (§3 e §6.0).
// Funções puras, sem dependência de React, para poderem ser testadas com node --test.

/** Caminhos oficiais (Cap. 9, L15 e L31–42) mais Caos (regra da casa, §3.1). */
export const MAGIC_PATHS = [
  'Fogo',
  'Água',
  'Ar',
  'Terra',
  'Luz',
  'Trevas',
  'Plantas',
  'Animais',
  'Humanos',
  'Mortos',
  'Extra-planar',
  'Meta-magia',
  'Caos',
] as const;

export type MagicPath = (typeof MAGIC_PATHS)[number];

export const MAGIC_FORMS = ['criar', 'controlar', 'entender'] as const;
export type MagicForm = (typeof MAGIC_FORMS)[number];

export const MAGIC_FORM_LABELS: Record<MagicForm, string> = {
  criar: 'Criar',
  controlar: 'Controlar',
  entender: 'Entender',
};

/** Máximo de Focus por Caminho (Cap. 9, L52). */
export const PATH_MAX = 4;
/** Máximo de Focus por Forma (Cap. 9, L52). */
export const FORM_MAX = 10;

/** PM concedidos por nível de Poderes Mágicos (Cap. 6, L294–298). Índice = nível do aprimoramento. */
export const ARCANE_PM_BY_LEVEL = [0, 1, 2, 3, 5, 7] as const;
/** Focus concedido por nível de Poderes Mágicos (Cap. 6, L294–298). */
export const ARCANE_FOCUS_BY_LEVEL = [0, 2, 3, 5, 7, 9] as const;
/** Fé inicial por nível de Pontos de Fé (Cap. 6, L306–310). */
export const FAITH_BY_LEVEL = [0, 1, 2, 3, 5, 7] as const;

export const PODERES_MAGICOS = 'Poderes Mágicos';
export const PONTOS_DE_FE = 'Pontos de Fé';

export type MagicProfile = 'arcano' | 'divino' | 'nenhum';

const stripAccents = (s: string): string => s.normalize('NFD').replace(/[̀-ͯ]/g, '');
const norm = (s: string): string => stripAccents((s || '').toLowerCase()).trim();

const clampLevel = (level: number, max: number): number => {
  const n = Math.floor(Number(level) || 0);
  if (n <= 0) return 0;
  return Math.min(n, max);
};

const levelsAboveFirst = (characterLevel: number): number =>
  Math.max(0, Math.floor(Number(characterLevel) || 1) - 1);

/**
 * Nível de um aprimoramento na lista ("Poderes Mágicos Nível 3" → 3).
 * Sem "Nível N" explícito, vale 1. Ausente, 0. Comparação ignora caixa e acentos.
 */
export const parseEnhancementLevel = (aprimoramentos: readonly (string | null | undefined)[] | null | undefined, nome: string): number => {
  const target = norm(nome);
  for (const item of aprimoramentos || []) {
    if (!item) continue;
    if (norm(item).includes(target)) {
      const match = item.match(/(?:Nível|Nivel)\s*(\d+)/i);
      return match ? parseInt(match[1], 10) : 1;
    }
  }
  return 0;
};

/** Perfil mágico. Pelo D2 não existe "ambos"; se os dois vierem de dados antigos, Poderes Mágicos prevalece. */
export const getMagicProfile = ({ poderesMagicosLevel, pontosFeLevel }: { poderesMagicosLevel: number; pontosFeLevel: number }): MagicProfile => {
  if ((Number(poderesMagicosLevel) || 0) > 0) return 'arcano';
  if ((Number(pontosFeLevel) || 0) > 0) return 'divino';
  return 'nenhum';
};

/** PM do arcano = PM do aprimoramento (×2 se Feiticeiro, Cap. 5, L125) + 1 por nível acima do 1º (§3.3). */
export const getArcaneMagicPoints = (pmLevel: number, characterLevel: number, { isFeiticeiro = false }: { isFeiticeiro?: boolean } = {}): number => {
  const lvl = clampLevel(pmLevel, 5);
  if (lvl === 0) return 0;
  const fromEnhancement = ARCANE_PM_BY_LEVEL[lvl] * (isFeiticeiro ? 2 : 1);
  return fromEnhancement + levelsAboveFirst(characterLevel);
};

/** Focus do arcano = Focus do aprimoramento + 1 por nível acima do 1º (§3.3). Sem +1 base. */
export const getArcaneFocusPoints = (pmLevel: number, characterLevel: number): number => {
  const lvl = clampLevel(pmLevel, 5);
  if (lvl === 0) return 0;
  return ARCANE_FOCUS_BY_LEVEL[lvl] + levelsAboveFirst(characterLevel);
};

/** Fé = inicial do aprimoramento (1/2/3/5/7) + 1 por nível acima do 1º (§3.3, opção b). */
export const getFaithPoints = (feLevel: number, characterLevel: number): number => {
  const lvl = clampLevel(feLevel, 5);
  if (lvl === 0) return 0;
  return FAITH_BY_LEVEL[lvl] + levelsAboveFirst(characterLevel);
};

export interface RitualSpellLike {
  forma?: MagicForm | string | null;
  criar?: number | string | null;
  controlar?: number | string | null;
  entender?: number | string | null;
  caminhosValores?: { [nome: string]: number | string } | null;
}

const isMagicForm = (v: unknown): v is MagicForm => typeof v === 'string' && (MAGIC_FORMS as readonly string[]).includes(v);

/**
 * Focus total do ritual (Cap. 9, L54): Forma + Caminho; em combinações, a menor Forma + o menor Caminho.
 * D6: a Forma marcada na magia vale o que tiver (0 é válido). Sem Forma marcada (magias antigas),
 * usa a menor Forma com pontos. Feiticeiro não usa Formas (Cap. 5, L127): a Forma vale sempre 0.
 */
export const getRitualFocus = (spell: RitualSpellLike, { isFeiticeiro = false }: { isFeiticeiro?: boolean } = {}): number => {
  let formValue = 0;
  if (!isFeiticeiro) {
    if (isMagicForm(spell.forma)) {
      formValue = Math.max(0, Number(spell[spell.forma]) || 0);
    } else {
      const used = MAGIC_FORMS.map(f => Number(spell[f]) || 0).filter(v => v > 0);
      formValue = used.length > 0 ? Math.min(...used) : 0;
    }
  }
  const paths = Object.values(spell.caminhosValores || {}).map(v => Number(v) || 0).filter(v => v > 0);
  const pathValue = paths.length > 0 ? Math.min(...paths) : 0;
  return formValue + pathValue;
};

/** +50% arredondado para cima (Potencializar Magia, Cap. 6, L328). */
export const applyPotencializar = (value: number, potencializar: boolean): number =>
  potencializar && value > 0 ? Math.ceil(value * 1.5) : value;

/** Custo base pela faixa de Focus (Cap. 9, L60): 1–2 → 1, 3–4 → 2, 5–6 → 3, 7+ → 4. Focus 0 → 0. */
export const getBaseSpellCost = (focus: number): number => {
  const f = Math.floor(Number(focus) || 0);
  if (f <= 0) return 0;
  if (f <= 2) return 1;
  if (f <= 4) return 2;
  if (f <= 6) return 3;
  return 4;
};

/** Custo em PM da magia arcana, com Potencializar Magia se houver. */
export const getSpellCost = (focus: number, { potencializar = false }: { potencializar?: boolean } = {}): number =>
  applyPotencializar(getBaseSpellCost(focus), potencializar);

/** Soma de todos os pontos colocados em Formas e Caminhos (Fé gasta 1:1 na ativação divina). */
export const getAllocatedPoints = (spell: RitualSpellLike): number => {
  const forms = MAGIC_FORMS.reduce((sum, f) => sum + Math.max(0, Number(spell[f]) || 0), 0);
  const paths = Object.values(spell.caminhosValores || {}).reduce<number>((sum, v) => sum + Math.max(0, Number(v) || 0), 0);
  return forms + paths;
};

/** Custo de ativação divina em Fé: soma dos pontos alocados, +50% com Potencializar (D8). */
export const getDivineActivationCost = (pontosAlocados: number, { potencializar = false }: { potencializar?: boolean } = {}): number =>
  applyPotencializar(Math.max(0, Math.floor(Number(pontosAlocados) || 0)), potencializar);

export interface ParsedFocus {
  criar: number;
  controlar: number;
  entender: number;
  caminhos: { [nome: string]: number };
}

const escapeRegex = (s: string): string => s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');

/**
 * Lê uma string de Focus ("Criar 2, Fogo 3, Extra-planar 1").
 * Usa fronteira de palavra (não casa "Ar" dentro de "Controlar" ou "Extra-planar") e aceita hífen.
 */
export const parseFocusString = (focusStr: string | null | undefined): ParsedFocus => {
  const result: ParsedFocus = { criar: 0, controlar: 0, entender: 0, caminhos: {} };
  if (!focusStr) return result;
  const cleaned = norm(focusStr);
  // Fronteira: início/fim ou caractere que não é letra, dígito nem hífen.
  const pattern = (name: string) => new RegExp(`(?:^|[^a-z0-9-])${escapeRegex(norm(name))}\\s*(\\d+)`);

  for (const form of MAGIC_FORMS) {
    const m = cleaned.match(pattern(form));
    if (m) result[form] = parseInt(m[1], 10);
  }
  for (const path of MAGIC_PATHS) {
    const m = cleaned.match(pattern(path));
    if (m) result.caminhos[path] = parseInt(m[1], 10);
  }
  return result;
};

/** Formata Formas e Caminhos como string de Focus, só com valores > 0 (a Forma marcada aparece mesmo com 0, D6). */
export const formatFocusString = (spell: RitualSpellLike): string => {
  const parts: string[] = [];
  for (const f of MAGIC_FORMS) {
    const v = Number(spell[f]) || 0;
    if (v > 0 || spell.forma === f) parts.push(`${MAGIC_FORM_LABELS[f]} ${v}`);
  }
  for (const [nome, valor] of Object.entries(spell.caminhosValores || {})) {
    const v = Number(valor) || 0;
    if (v > 0) parts.push(`${nome} ${v}`);
  }
  return parts.join(', ') || 'Nenhum';
};

export interface FocusAllocationLike {
  criar?: number | string | null;
  controlar?: number | string | null;
  entender?: number | string | null;
  caminhos?: { nome: string; valor: number | string }[] | null;
}

/** Valida a distribuição permanente de Focus do arcano. Retorna mensagens de erro (vazia = válida). */
export const validateFocusAllocation = (
  alloc: FocusAllocationLike,
  { total, isFeiticeiro = false }: { total: number; isFeiticeiro?: boolean },
): string[] => {
  const errors: string[] = [];
  const forms = MAGIC_FORMS.map(f => ({ f, v: Number(alloc[f]) || 0 }));
  const caminhos = (alloc.caminhos || []).map(c => ({ nome: c.nome, v: Number(c.valor) || 0 }));

  for (const { f, v } of forms) {
    if (v < 0) errors.push(`${MAGIC_FORM_LABELS[f]} não pode ser negativo.`);
    if (v > FORM_MAX) errors.push(`${MAGIC_FORM_LABELS[f]} passa do máximo de ${FORM_MAX}.`);
    if (isFeiticeiro && v > 0) errors.push(`Feiticeiros não colocam Focus em Formas (${MAGIC_FORM_LABELS[f]}).`);
  }
  for (const { nome, v } of caminhos) {
    if (!(MAGIC_PATHS as readonly string[]).includes(nome)) errors.push(`Caminho desconhecido: ${nome}.`);
    if (v < 0) errors.push(`${nome} não pode ser negativo.`);
    if (v > PATH_MAX) errors.push(`${nome} passa do máximo de ${PATH_MAX}.`);
  }

  const sum = forms.reduce((s, x) => s + x.v, 0) + caminhos.reduce((s, x) => s + x.v, 0);
  if (sum > total) errors.push(`Pontos excedidos: ${sum} de ${total}.`);
  if (!caminhos.some(c => c.v > 0)) errors.push('Coloque pelo menos 1 ponto em um Caminho.');
  return errors;
};

/** D2: aprimoramento bloqueado pela presença do outro (Poderes Mágicos × Pontos de Fé). */
export const getExclusiveMagicEnhancement = (aprimoramentos: readonly (string | null | undefined)[] | null | undefined): typeof PODERES_MAGICOS | typeof PONTOS_DE_FE | null => {
  if (parseEnhancementLevel(aprimoramentos, PODERES_MAGICOS) > 0) return PONTOS_DE_FE;
  if (parseEnhancementLevel(aprimoramentos, PONTOS_DE_FE) > 0) return PODERES_MAGICOS;
  return null;
};

/** Indica se um nome de aprimoramento é o mesmo que outro, ignorando caixa, acentos e sufixo de nível. */
export const isSameEnhancement = (candidate: string, nome: string): boolean => norm(candidate).includes(norm(nome));
