import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readResetToken } from './passwordResetLink.ts';

const TOKEN = 'Zm9vYmFyLXRva2VuX2Jhc2U2NHVybC0xMjM0NTY3ODk';

test('lê o token do fragmento, com ou sem o #', () => {
  assert.equal(readResetToken(`#token=${TOKEN}`), TOKEN);
  assert.equal(readResetToken(`token=${TOKEN}`), TOKEN);
});

test('ignora outros parâmetros do fragmento', () => {
  assert.equal(readResetToken(`#a=1&token=${TOKEN}&b=2`), TOKEN);
});

test('sem token ou fragmento vazio devolve null', () => {
  assert.equal(readResetToken(''), null);
  assert.equal(readResetToken('#'), null);
  assert.equal(readResetToken('#outro=valor'), null);
  assert.equal(readResetToken('#token='), null);
});

test('rejeita token com formato inválido', () => {
  assert.equal(readResetToken('#token=curto'), null);
  assert.equal(readResetToken(`#token=${TOKEN}<script>`), null);
  assert.equal(readResetToken(`#token=${'a'.repeat(200)}`), null);
  assert.equal(readResetToken('#token=com espaço no meio 1234567890'), null);
});
