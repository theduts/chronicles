import { test } from 'node:test';
import assert from 'node:assert/strict';
import {
  MAGIC_PATHS,
  parseEnhancementLevel,
  getMagicProfile,
  getArcaneMagicPoints,
  getArcaneFocusPoints,
  getFaithPoints,
  getRitualFocus,
  getSpellCost,
  getBaseSpellCost,
  getAllocatedPoints,
  getDivineActivationCost,
  parseFocusString,
  formatFocusString,
  validateFocusAllocation,
  getExclusiveMagicEnhancement,
} from './magicRules.ts';

test('MAGIC_PATHS tem os 13 Caminhos da decisão §3.1', () => {
  assert.equal(MAGIC_PATHS.length, 13);
  for (const p of ['Mortos', 'Extra-planar', 'Meta-magia', 'Caos']) assert.ok((MAGIC_PATHS as readonly string[]).includes(p));
  for (const p of ['Metais', 'Arcano', 'Morte']) assert.ok(!(MAGIC_PATHS as readonly string[]).includes(p));
});

test('parseEnhancementLevel lê o nível, ignora caixa e acentos', () => {
  assert.equal(parseEnhancementLevel(['Poderes Mágicos Nível 3'], 'Poderes Mágicos'), 3);
  assert.equal(parseEnhancementLevel(['poderes magicos nivel 2'], 'Poderes Mágicos'), 2);
  assert.equal(parseEnhancementLevel(['Pontos de Fé'], 'Pontos de Fé'), 1);
  assert.equal(parseEnhancementLevel(['Pontos de Fe Nivel 4'], 'Pontos de Fé'), 4);
  assert.equal(parseEnhancementLevel(['Visão na Penumbra'], 'Pontos de Fé'), 0);
  assert.equal(parseEnhancementLevel([], 'Pontos de Fé'), 0);
  assert.equal(parseEnhancementLevel(null, 'Pontos de Fé'), 0);
  assert.equal(parseEnhancementLevel(['', null, undefined], 'Pontos de Fé'), 0);
});

test('getMagicProfile: arcano prevalece, divino, nenhum', () => {
  assert.equal(getMagicProfile({ poderesMagicosLevel: 1, pontosFeLevel: 0 }), 'arcano');
  assert.equal(getMagicProfile({ poderesMagicosLevel: 0, pontosFeLevel: 2 }), 'divino');
  assert.equal(getMagicProfile({ poderesMagicosLevel: 2, pontosFeLevel: 2 }), 'arcano');
  assert.equal(getMagicProfile({ poderesMagicosLevel: 0, pontosFeLevel: 0 }), 'nenhum');
});

test('getArcaneMagicPoints: tabela + nível, Feiticeiro dobra só o aprimoramento', () => {
  assert.equal(getArcaneMagicPoints(1, 1), 1);
  assert.equal(getArcaneMagicPoints(3, 3), 5);
  assert.equal(getArcaneMagicPoints(5, 1), 7);
  assert.equal(getArcaneMagicPoints(1, 3, { isFeiticeiro: true }), 4);
  assert.equal(getArcaneMagicPoints(0, 10), 0);
  assert.equal(getArcaneMagicPoints(9, 1), 7, 'nível acima de 5 é limitado a 5');
});

test('getArcaneFocusPoints: tabela + nível, sem +1 base', () => {
  assert.equal(getArcaneFocusPoints(1, 1), 2);
  assert.equal(getArcaneFocusPoints(3, 3), 7);
  assert.equal(getArcaneFocusPoints(5, 2), 10);
  assert.equal(getArcaneFocusPoints(0, 5), 0);
});

test('getFaithPoints: inicial do aprimoramento + nível − 1 (opção b)', () => {
  assert.equal(getFaithPoints(1, 1), 1);
  assert.equal(getFaithPoints(5, 10), 16, 'Radical no nível 10');
  assert.equal(getFaithPoints(1, 10), 10, 'Seguidor no nível 10');
  assert.equal(getFaithPoints(4, 1), 5);
  assert.equal(getFaithPoints(0, 10), 0);
});

test('getRitualFocus: Forma marcada + menor Caminho; Forma 0 válida; Feiticeiro sem Forma', () => {
  assert.equal(getRitualFocus({ forma: 'criar', criar: 2, caminhosValores: { Fogo: 3 } }), 5);
  assert.equal(getRitualFocus({ forma: 'criar', criar: 0, caminhosValores: { Ar: 3 } }), 3, 'Criar Ar 3 com Forma 0');
  assert.equal(getRitualFocus({ forma: 'entender', criar: 4, entender: 1, caminhosValores: { Luz: 2 } }), 3);
  assert.equal(getRitualFocus({ criar: 3, controlar: 2, caminhosValores: { Fogo: 4, Ar: 2 } }), 4, 'combinação sem forma marcada: menor + menor');
  assert.equal(getRitualFocus({ forma: 'criar', criar: 3, caminhosValores: { Fogo: 2 } }, { isFeiticeiro: true }), 2);
  assert.equal(getRitualFocus({ caminhosValores: { Fogo: 0 } }), 0);
  assert.equal(getRitualFocus({}), 0);
});

test('getSpellCost: faixas do Cap. 9 e Potencializar', () => {
  assert.deepEqual([0, 1, 2, 3, 4, 5, 6, 7, 12].map(getBaseSpellCost), [0, 1, 1, 2, 2, 3, 3, 4, 4]);
  assert.equal(getSpellCost(5), 3);
  assert.equal(getSpellCost(5, { potencializar: true }), 5);
  assert.equal(getSpellCost(1, { potencializar: true }), 2);
  assert.equal(getSpellCost(0, { potencializar: true }), 0);
});

test('getDivineActivationCost: soma alocada, +50% com Potencializar', () => {
  const spell = { forma: 'criar' as const, criar: 1, caminhosValores: { Luz: 3 } };
  assert.equal(getAllocatedPoints(spell), 4);
  assert.equal(getDivineActivationCost(4), 4);
  assert.equal(getDivineActivationCost(4, { potencializar: true }), 6);
  assert.equal(getDivineActivationCost(0, { potencializar: true }), 0);
});

test('parseFocusString: fronteira de palavra e hífen', () => {
  const a = parseFocusString('Controlar 3, Luz 2');
  assert.equal(a.controlar, 3);
  assert.deepEqual(a.caminhos, { Luz: 2 });

  const b = parseFocusString('Criar 1, Extra-planar 2, Meta-magia 1');
  assert.deepEqual(b.caminhos, { 'Extra-planar': 2, 'Meta-magia': 1 });

  const c = parseFocusString('Entender 2, Ar 3, Água 1, Mortos 4');
  assert.equal(c.entender, 2);
  assert.deepEqual(c.caminhos, { Ar: 3, 'Água': 1, Mortos: 4 });

  assert.deepEqual(parseFocusString(''), { criar: 0, controlar: 0, entender: 0, caminhos: {} });
  assert.deepEqual(parseFocusString('Metais 2').caminhos, {});
});

test('formatFocusString inverte o parse', () => {
  const s = formatFocusString({ criar: 2, controlar: 0, caminhosValores: { Fogo: 3, Ar: 0 } });
  assert.equal(s, 'Criar 2, Fogo 3');
  assert.equal(formatFocusString({}), 'Nenhum');
  assert.equal(formatFocusString({ forma: 'criar', criar: 0, caminhosValores: { Ar: 3 } }), 'Criar 0, Ar 3');
});

test('validateFocusAllocation: limites, Feiticeiro, Caminho desconhecido, total', () => {
  assert.deepEqual(validateFocusAllocation({ criar: 2, caminhos: [{ nome: 'Fogo', valor: 3 }] }, { total: 5 }), []);
  assert.deepEqual(validateFocusAllocation({ caminhos: [{ nome: 'Ar', valor: 3 }] }, { total: 3 }), [], 'Forma 0 é válida (D6)');

  assert.ok(validateFocusAllocation({ caminhos: [{ nome: 'Fogo', valor: 5 }] }, { total: 10 }).some(e => e.includes('máximo de 4')));
  assert.ok(validateFocusAllocation({ criar: 11, caminhos: [{ nome: 'Fogo', valor: 1 }] }, { total: 20 }).some(e => e.includes('máximo de 10')));
  assert.ok(validateFocusAllocation({ criar: 1, caminhos: [{ nome: 'Fogo', valor: 1 }] }, { total: 5, isFeiticeiro: true }).some(e => e.includes('Feiticeiros')));
  assert.ok(validateFocusAllocation({ caminhos: [{ nome: 'Metais', valor: 1 }] }, { total: 5 }).some(e => e.includes('desconhecido')));
  assert.ok(validateFocusAllocation({ criar: 3, caminhos: [{ nome: 'Fogo', valor: 3 }] }, { total: 5 }).some(e => e.includes('excedidos')));
  assert.ok(validateFocusAllocation({ criar: 3, caminhos: [] }, { total: 5 }).some(e => e.includes('Caminho')));
  assert.ok(validateFocusAllocation({ criar: -1, caminhos: [{ nome: 'Fogo', valor: 1 }] }, { total: 5 }).some(e => e.includes('negativo')));
});

test('getExclusiveMagicEnhancement (D2)', () => {
  assert.equal(getExclusiveMagicEnhancement(['Poderes Mágicos Nível 2']), 'Pontos de Fé');
  assert.equal(getExclusiveMagicEnhancement(['Pontos de Fé Nível 1']), 'Poderes Mágicos');
  assert.equal(getExclusiveMagicEnhancement(['Ambidestria']), null);
  assert.equal(getExclusiveMagicEnhancement(undefined), null);
});
