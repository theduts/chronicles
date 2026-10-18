import { test } from 'node:test';
import assert from 'node:assert/strict';
import { characterPhraseParts, characterPhraseText } from './characterPhrase.ts';

test('sem nomes ou só espaços retorna null', () => {
  assert.equal(characterPhraseText([]), null);
  assert.equal(characterPhraseText(['  ']), null);
  assert.equal(characterPhraseParts([]), null);
});

test('um personagem usa singular', () => {
  assert.equal(characterPhraseText(['Mira']), 'Mira ficará sem campanha');
});

test('dois personagens em ordem alfabética', () => {
  assert.equal(characterPhraseText(['Mira', 'Aldric']), 'Aldric e Mira ficarão sem campanha');
});

test('três personagens usam vírgula e "e"', () => {
  assert.equal(
    characterPhraseText(['Corvo', 'Aldric', 'Mira']),
    'Aldric, Corvo e Mira ficarão sem campanha',
  );
});

test('quatro personagens mostram três e "mais 1 personagem"', () => {
  assert.equal(
    characterPhraseText(['Mira', 'Bruno', 'Aldric', 'Corvo']),
    'Aldric, Bruno, Corvo e mais 1 personagem ficarão sem campanha',
  );
});

test('seis personagens mostram três e "mais 3 personagens"', () => {
  assert.equal(
    characterPhraseText(['F', 'E', 'D', 'C', 'B', 'A']),
    'A, B, C e mais 3 personagens ficarão sem campanha',
  );
});

test('acentos ordenam com localeCompare pt-BR', () => {
  assert.equal(characterPhraseText(['Bruno', 'Ágata']), 'Ágata e Bruno ficarão sem campanha');
});

test('partes marcam nomes como name e o resto como text', () => {
  const parts = characterPhraseParts(['Mira', 'Bruno', 'Aldric', 'Corvo']);
  assert.ok(parts);
  const names = parts.filter((p) => p.kind === 'name').map((p) => p.value);
  assert.deepEqual(names, ['Aldric', 'Bruno', 'Corvo']);
  const text = parts.filter((p) => p.kind === 'text').map((p) => p.value).join('');
  assert.ok(text.includes('mais 1 personagem'));
  assert.ok(text.endsWith(' ficarão sem campanha'));
});
