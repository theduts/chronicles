// Regras de pontos de perícia: ganho por nível e teto do 1º nível.
// Funções puras, sem dependência de React, para poderem ser testadas com node --test.

/** No 1º nível, nenhuma perícia passa de 50 pontos gastos + Atributo (Cap. 2, L175; Cap. 7, L27). */
export const SKILL_LEVEL1_MAX_SPENT = 50;

export interface LevelUpRuleLike {
  pericias?: number | string | null;
  pericias_mundanas?: number | string | null;
  pericias_misticas?: number | string | null;
}

/**
 * Pontos de perícia ganhos ao chegar num nível.
 * Com os campos separados, conjurador recebe os místicos e os demais os mundanos (Cap. 5, L413–414).
 * Sem eles, vale o campo único `pericias` (formato antigo da tabela).
 */
export const getLevelSkillPoints = (rule: LevelUpRuleLike | null | undefined, isMagicUser: boolean): number => {
  if (!rule) return 0;
  const hasSplit = rule.pericias_mundanas !== undefined || rule.pericias_misticas !== undefined;
  if (hasSplit) {
    return Math.max(0, Number(isMagicUser ? rule.pericias_misticas : rule.pericias_mundanas) || 0);
  }
  return Math.max(0, Number(rule.pericias) || 0);
};

/** Soma dos pontos de perícia ganhos do 2º nível até o nível atual. */
export const getAccumulatedLevelSkillPoints = (
  rules: Record<string, LevelUpRuleLike | undefined> | null | undefined,
  currentLevel: number,
  isMagicUser: boolean,
): number => {
  let total = 0;
  const level = Math.floor(Number(currentLevel) || 1);
  for (let i = 2; i <= level; i++) {
    total += getLevelSkillPoints(rules?.[String(i)], isMagicUser);
  }
  return total;
};

export interface SkillSpentLike {
  group?: string | null;
  chosenSubgroup?: string | null;
  gasto?: number | string | null;
  atkGasto?: number | string | null;
  defGasto?: number | string | null;
  requer_ataque_defesa?: boolean | null;
}

export interface SkillCapViolation {
  label: string;
  spent: number;
}

const skillLabel = (s: SkillSpentLike): string =>
  s.chosenSubgroup ? `${s.group || ''} (${s.chosenSubgroup})` : (s.group || '');

/**
 * Perícias acima do teto do 1º nível. Combate tem dois valores (ataque e defesa), e cada um respeita o teto.
 * A partir do 2º nível o teto deixa de valer (Cap. 7, L27).
 */
export const getSkillCapViolations = (skills: readonly SkillSpentLike[] | null | undefined, level: number): SkillCapViolation[] => {
  if ((Math.floor(Number(level) || 1)) > 1) return [];
  const violations: SkillCapViolation[] = [];
  for (const s of skills || []) {
    if (!s) continue;
    const spent = s.requer_ataque_defesa
      ? Math.max(Number(s.atkGasto) || 0, Number(s.defGasto) || 0)
      : Number(s.gasto) || 0;
    if (spent > SKILL_LEVEL1_MAX_SPENT) violations.push({ label: skillLabel(s), spent });
  }
  return violations;
};
