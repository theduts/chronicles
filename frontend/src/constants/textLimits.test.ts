import { test } from 'node:test';
import assert from 'node:assert/strict';
import { TEXT_LIMITS, formatLimit, limitReachedLabel, wouldExceed } from './textLimits.ts';

test('TEXT_LIMITS possui os valores exatos espelhados do backend', () => {
  assert.deepEqual(TEXT_LIMITS, {
    CODE: 20,
    SHORT: 50,
    REWARD_ITEM: 100,
    NOTE_TITLE: 200,
    DESCRIPTION: 300,
    FEEDBACK: 2000,
    LINK: 2048,
    NOTE_CONTENT: 10000,
    LONG: 50000,
  });
});

test('formatLimit formata números no padrão pt-BR com ponto para milhares', () => {
  assert.equal(formatLimit(50000), '50.000');
  assert.equal(formatLimit(10000), '10.000');
  assert.equal(formatLimit(2048), '2.048');
  assert.equal(formatLimit(300), '300');
  assert.equal(formatLimit(50), '50');
});

test('limitReachedLabel gera texto padrão "Limite atingido (N)"', () => {
  assert.equal(limitReachedLabel(50000), 'Limite atingido (50.000)');
  assert.equal(limitReachedLabel(10000), 'Limite atingido (10.000)');
  assert.equal(limitReachedLabel(300), 'Limite atingido (300)');
});

test('wouldExceed é verdadeiro apenas quando a soma excede estritamente o limite', () => {
  assert.equal(wouldExceed(100, 50, 150), false); // exatamente no limite é permitido
  assert.equal(wouldExceed(100, 51, 150), true);  // estouro
  assert.equal(wouldExceed(0, 10000, 10000), false);
  assert.equal(wouldExceed(9999, 1, 10000), false);
  assert.equal(wouldExceed(9999, 2, 10000), true);
  assert.equal(wouldExceed(10000, 1, 10000), true);
});
