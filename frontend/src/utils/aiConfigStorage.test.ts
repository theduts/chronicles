import test from 'node:test';
import assert from 'node:assert/strict';
import {
  buildAiConfigStorageKey,
  clearUserAiConfig,
  getEffectiveAiModel,
  isAiConfigReady,
  loadUserAiConfig,
  saveUserAiConfig,
  type StorageLike,
} from './aiConfigStorage.ts';

function createMemoryStorage(): StorageLike {
  const map = new Map<string, string>();
  return {
    getItem: (k) => map.get(k) ?? null,
    setItem: (k, v) => { map.set(k, v); },
    removeItem: (k) => { map.delete(k); },
  };
}

test('salva e carrega configuração isolada por userId em localStorage', () => {
  const storages = { local: createMemoryStorage(), session: createMemoryStorage() };

  saveUserAiConfig('user-1', {
    provider: 'GEMINI',
    model: 'gemini-2.5-flash',
    useCustomModel: false,
    customModel: '',
    apiKey: 'AIza-secret-1',
    storageMode: 'local',
  }, storages);

  const loaded = loadUserAiConfig('user-1', storages);
  assert.ok(loaded);
  assert.equal(loaded.provider, 'GEMINI');
  assert.equal(loaded.apiKey, 'AIza-secret-1');
  assert.equal(loadUserAiConfig('user-2', storages), null);
  assert.equal(storages.local.getItem(buildAiConfigStorageKey('user-1')) !== null, true);
  assert.equal(storages.session.getItem(buildAiConfigStorageKey('user-1')), null);
});

test('migra de localStorage para sessionStorage ao trocar storageMode e limpa ambos ao remover', () => {
  const storages = { local: createMemoryStorage(), session: createMemoryStorage() };

  saveUserAiConfig('user-1', {
    provider: 'OPENAI',
    model: 'gpt-4.1-mini',
    useCustomModel: false,
    customModel: '',
    apiKey: 'sk-123',
    storageMode: 'local',
  }, storages);

  saveUserAiConfig('user-1', {
    provider: 'OPENAI',
    model: 'gpt-4.1-mini',
    useCustomModel: true,
    customModel: 'gpt-4.1-custom',
    apiKey: 'sk-123',
    storageMode: 'session',
  }, storages);

  assert.equal(storages.local.getItem(buildAiConfigStorageKey('user-1')), null);
  const loaded = loadUserAiConfig('user-1', storages);
  assert.ok(loaded);
  assert.equal(loaded.storageMode, 'session');
  assert.equal(getEffectiveAiModel(loaded), 'gpt-4.1-custom');
  assert.equal(isAiConfigReady(loaded), true);

  clearUserAiConfig('user-1', storages);
  assert.equal(loadUserAiConfig('user-1', storages), null);
});

test('isAiConfigReady exige apiKey e modelo efetivo não vazios', () => {
  assert.equal(isAiConfigReady(null), false);
  assert.equal(
    isAiConfigReady({
      provider: 'CLAUDE',
      model: 'claude-sonnet-4-5',
      useCustomModel: true,
      customModel: '   ',
      apiKey: 'sk-ant',
      storageMode: 'local',
    }),
    false
  );
});
