import test from 'node:test';
import assert from 'node:assert/strict';
import { buildCharacterBackgroundContext, hasMinimalAiContext } from './aiContextBuilders.ts';

test('buildCharacterBackgroundContext envia ficha completa em GENERATE e resumo mínimo em IMPROVE', () => {
  const input = {
    name: 'Aldric',
    race: 'Humano',
    class: 'Paladino',
    alignment: 'Leal e Bom',
    attributes: { FOR: 15, AGI: 11 },
    skills: [{ name: 'Espadas', total: 65 }],
    enhancements: [{ name: 'Nobreza' }, { name: 'Inimigo' }],
  };

  const genCtx = buildCharacterBackgroundContext(input, 'GENERATE');
  assert.equal(genCtx.nome, 'Aldric');
  assert.deepEqual(genCtx.aprimoramentos, ['Nobreza', 'Inimigo']);
  assert.deepEqual(genCtx.pericias, ['Espadas (65)']);
  assert.deepEqual(genCtx.atributos, { FOR: 15, AGI: 11 });

  const impCtx = buildCharacterBackgroundContext(input, 'IMPROVE');
  assert.equal(impCtx.nome, 'Aldric');
  assert.equal(impCtx.raca, 'Humano');
  assert.equal(impCtx.atributos, undefined);
  assert.equal(impCtx.pericias, undefined);
});

test('hasMinimalAiContext detecta ficha vazia vs preenchida', () => {
  assert.equal(hasMinimalAiContext('CHARACTER_BACKGROUND', {}), false);
  assert.equal(hasMinimalAiContext('CHARACTER_BACKGROUND', { nome: 'Aldric' }), true);
  assert.equal(hasMinimalAiContext('NPC_DESCRIPTION', { nome: 'Varek' }), true);
});
