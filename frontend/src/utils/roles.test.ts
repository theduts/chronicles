import { test } from 'node:test';
import assert from 'node:assert/strict';
import { isAdminUser } from './roles.ts';

test('isAdminUser identifica administradores e rejeita usuários comuns ou nulos', () => {
  assert.equal(isAdminUser({ role: 'ROLE_ADMIN' }), true);
  assert.equal(isAdminUser({ role: 'dm' }), true);
  assert.equal(isAdminUser({ role: 'player' }), false);
  assert.equal(isAdminUser({ role: 'other' }), false);
  assert.equal(isAdminUser({ role: '' }), false);
  assert.equal(isAdminUser(null), false);
  assert.equal(isAdminUser(undefined), false);
  assert.equal(isAdminUser({}), false);
});
