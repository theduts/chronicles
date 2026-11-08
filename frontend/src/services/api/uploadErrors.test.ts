import { test } from 'node:test';
import assert from 'node:assert/strict';
import { AxiosError } from 'axios';
import { isDefinitiveReject } from './uploadErrors.ts';

const withStatus = (status: number) =>
  new AxiosError('x', 'ERR', undefined, undefined, { status, data: {}, statusText: '', headers: {}, config: {} as never });

test('4xx (exceto 408) é rejeição definitiva', () => {
  for (const s of [400, 404, 429]) assert.equal(isDefinitiveReject(withStatus(s)), true, String(s));
});

test('408 e 5xx são ambíguos', () => {
  for (const s of [408, 500, 502, 503, 504]) assert.equal(isDefinitiveReject(withStatus(s)), false, String(s));
});

test('erro axios sem response (timeout/rede) é ambíguo', () => {
  assert.equal(isDefinitiveReject(new AxiosError('timeout', 'ECONNABORTED')), false);
});

test('erro não-axios é ambíguo', () => {
  assert.equal(isDefinitiveReject(new Error('boom')), false);
  assert.equal(isDefinitiveReject(undefined), false);
  assert.equal(isDefinitiveReject({ response: { status: 400 } }), false);
});
