import { test } from 'node:test';
import assert from 'node:assert/strict';
import { decideUnauthorized } from './unauthorizedDecision.ts';

const base = {
  sentToken: 'old',
  currentToken: 'old',
  sentUserId: 'u1',
  currentUserId: 'u1',
  alreadyRetried: false,
};

test('token recusado é o atual: desloga', () => {
  assert.equal(decideUnauthorized(base), 'logout');
});

test('token trocado para o mesmo usuário (troca de senha, outra aba): repete uma vez', () => {
  assert.equal(decideUnauthorized({ ...base, currentToken: 'new' }), 'retry');
});

test('já repetiu e o token mudou de novo: só rejeita, sem loop', () => {
  assert.equal(decideUnauthorized({ ...base, currentToken: 'newer', alreadyRetried: true }), 'reject');
});

test('outro usuário logou em outra aba: nunca repete com o token dele nem desloga a sessão dele', () => {
  assert.equal(decideUnauthorized({ ...base, currentToken: 'other', currentUserId: 'u2' }), 'reject');
});

test('requisição que saiu sem usuário não é repetida com o token de quem logou depois', () => {
  assert.equal(decideUnauthorized({ ...base, currentToken: 'new', sentUserId: null }), 'reject');
});

test('requisição anônima não derruba a sessão criada depois que ela saiu', () => {
  assert.equal(decideUnauthorized({ ...base, sentToken: null, sentUserId: null, currentToken: 'fresh' }), 'reject');
});

test('já deslogado: só rejeita', () => {
  assert.equal(decideUnauthorized({ ...base, currentToken: null, currentUserId: null }), 'reject');
});
