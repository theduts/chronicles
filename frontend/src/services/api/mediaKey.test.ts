import { test } from 'node:test';
import assert from 'node:assert/strict';
import { mediaKeyFromUrl, publicBaseFromUpload } from './mediaKey.ts';

const BASE = 'https://proj.supabase.co/storage/v1/object/public/chronicles';
const KEY = '3f2b8c1e-9a4d-4e6f-8b7a-1c2d3e4f5a6b.png';

test('URL do nosso storage devolve a key', () => {
  assert.equal(mediaKeyFromUrl(`${BASE}/${KEY}`, BASE), KEY);
  assert.equal(mediaKeyFromUrl(`${BASE}/${KEY}?v=2#x`, BASE), KEY);
  assert.equal(mediaKeyFromUrl(`${BASE}/${KEY}`, `${BASE}/`), KEY);
});

test('host externo com a mesma key é rejeitado', () => {
  assert.equal(mediaKeyFromUrl(`https://evil.example.com/${KEY}`, BASE), null);
  assert.equal(mediaKeyFromUrl(`https://cdn.example.com/chronicles/${KEY}`, BASE), null);
  assert.equal(mediaKeyFromUrl(`${BASE}.evil.com/${KEY}`, BASE), null);
});

test('path extra, key malformada, data URL e vazio são rejeitados', () => {
  assert.equal(mediaKeyFromUrl(`${BASE}/sub/${KEY}`, BASE), null);
  assert.equal(mediaKeyFromUrl(`${BASE}/not-a-key.png`, BASE), null);
  assert.equal(mediaKeyFromUrl(`data:image/png;base64,${KEY}`, BASE), null);
  assert.equal(mediaKeyFromUrl('', BASE), null);
  assert.equal(mediaKeyFromUrl(null, BASE), null);
  assert.equal(mediaKeyFromUrl(undefined, BASE), null);
});

test('sem base pública configurada nunca deriva key', () => {
  assert.equal(mediaKeyFromUrl(`${BASE}/${KEY}`, ''), null);
  assert.equal(mediaKeyFromUrl(`${BASE}/${KEY}`, null), null);
});

test('publicBaseFromUpload deduz a base da resposta do upload', () => {
  assert.equal(publicBaseFromUpload(`${BASE}/${KEY}`, KEY), BASE);
  assert.equal(publicBaseFromUpload(`${BASE}/outra.png`, KEY), null);
  assert.equal(publicBaseFromUpload(`${BASE}/${KEY}`, undefined), null);
});
