import { test } from 'node:test';
import assert from 'node:assert/strict';
import {
  SKILL_LEVEL1_MAX_SPENT,
  getLevelSkillPoints,
  getAccumulatedLevelSkillPoints,
  getSkillCapViolations,
} from './skillRules.ts';

test('getLevelSkillPoints: campos separados escolhem pelo perfil', () => {
  const rule = { pericias_mundanas: 25, pericias_misticas: 10 };
  assert.equal(getLevelSkillPoints(rule, true), 10);
  assert.equal(getLevelSkillPoints(rule, false), 25);
});

test('getLevelSkillPoints: formato antigo com campo único vale para todos', () => {
  assert.equal(getLevelSkillPoints({ pericias: 35 }, true), 35);
  assert.equal(getLevelSkillPoints({ pericias: 35 }, false), 35);
  assert.equal(getLevelSkillPoints(undefined, false), 0);
});

test('getAccumulatedLevelSkillPoints: soma do 2º nível ao atual', () => {
  const rules = {
    '1': { pericias_mundanas: 0, pericias_misticas: 0 },
    '2': { pericias_mundanas: 25, pericias_misticas: 10 },
    '3': { pericias_mundanas: 25, pericias_misticas: 10 },
    '4': { pericias_mundanas: 25, pericias_misticas: 10 },
  };
  assert.equal(getAccumulatedLevelSkillPoints(rules, 1, false), 0);
  assert.equal(getAccumulatedLevelSkillPoints(rules, 4, false), 75);
  assert.equal(getAccumulatedLevelSkillPoints(rules, 4, true), 30);
});

test('getSkillCapViolations: teto de 50 pontos gastos só no 1º nível', () => {
  const skills = [
    { group: 'Artes', chosenSubgroup: 'Instrumentos Musicais', gasto: 132 },
    { group: 'Furtividade', gasto: SKILL_LEVEL1_MAX_SPENT },
  ];
  assert.deepEqual(getSkillCapViolations(skills, 1), [{ label: 'Artes (Instrumentos Musicais)', spent: 132 }]);
  assert.deepEqual(getSkillCapViolations(skills, 2), []);
});

test('getSkillCapViolations: combate respeita o teto no ataque e na defesa', () => {
  const ok = { group: 'Armas Brancas', chosenSubgroup: 'Espada', requer_ataque_defesa: true, gasto: 90, atkGasto: 45, defGasto: 45 };
  const over = { group: 'Briga', requer_ataque_defesa: true, gasto: 70, atkGasto: 60, defGasto: 10 };
  assert.deepEqual(getSkillCapViolations([ok, over], 1), [{ label: 'Briga', spent: 60 }]);
});
