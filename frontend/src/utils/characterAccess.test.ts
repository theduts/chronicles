import { test } from 'node:test';
import assert from 'node:assert/strict';
import { canEditCharacterDirectly } from './characterAccess.ts';

test('canEditCharacterDirectly libera edição direta quando a ficha está sem campanha', () => {
  assert.equal(canEditCharacterDirectly(null, { id: 'u1', role: 'ROLE_USER' }, []), true);
  assert.equal(canEditCharacterDirectly(undefined, { id: 'u1', role: 'ROLE_USER' }, []), true);
  assert.equal(canEditCharacterDirectly('', { id: 'u1', role: 'ROLE_USER' }, []), true);
});

test('canEditCharacterDirectly exige revisão para jogador vinculado à campanha de outro Mestre', () => {
  const campaigns = [
    { id: 'c1', isDm: true, dmId: 'u1' },
    { id: 'c2', isDm: false, dmId: 'u2' },
  ];
  assert.equal(canEditCharacterDirectly('c2', { id: 'u1', role: 'ROLE_USER' }, campaigns), false);
  assert.equal(canEditCharacterDirectly('c-unknown', { id: 'u1', role: 'ROLE_USER' }, campaigns), false);
});

test('canEditCharacterDirectly libera edição direta para o Mestre daquela campanha específica e para ROLE_ADMIN', () => {
  const campaigns = [
    { id: 'c1', isDm: true, dmId: 'u1' },
    { id: 'c2', isDm: false, dmId: 'u2' },
  ];
  assert.equal(canEditCharacterDirectly('c1', { id: 'u1', role: 'ROLE_USER' }, campaigns), true);
  assert.equal(canEditCharacterDirectly('c2', { id: 'u2', role: 'ROLE_USER' }, campaigns), true);
  assert.equal(canEditCharacterDirectly('c2', { id: 'admin1', role: 'ROLE_ADMIN' }, campaigns), true);
});
