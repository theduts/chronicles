import { test } from 'node:test';
import assert from 'node:assert/strict';
import { AxiosError, AxiosHeaders } from 'axios';
import {
  ACCOUNT_DELETION_LOCAL_STORAGE_KEYS,
  doesConfirmationEmailMatch,
  extractDeleteErrorMessage,
  formatExistenceDuration,
  normalizeConfirmationEmail,
} from './accountDeletion.ts';

test('normalizeConfirmationEmail e doesConfirmationEmailMatch tratam espaços e capitalização mobile', () => {
  assert.equal(normalizeConfirmationEmail('  Hero.Player@Chronicles.COM '), 'hero.player@chronicles.com');
  assert.equal(doesConfirmationEmailMatch('Hero@Chronicles.com ', ' hero@chronicles.com'), true);
  assert.equal(doesConfirmationEmailMatch('outro@chronicles.com', 'hero@chronicles.com'), false);
  assert.equal(doesConfirmationEmailMatch('', ''), false);
  assert.equal(doesConfirmationEmailMatch('hero@chronicles.com', null), false);
});

test('formatExistenceDuration formata faixas de dias, meses, anos e datas inválidas', () => {
  const now = Date.parse('2026-12-04T15:00:00Z');
  const dayMs = 24 * 60 * 60 * 1000;

  assert.equal(formatExistenceDuration(null, now), 'Tempo indisponível');
  assert.equal(formatExistenceDuration('invalida', now), 'Tempo indisponível');
  assert.equal(formatExistenceDuration(new Date(now - 2 * 60 * 60 * 1000).toISOString(), now), 'Criada hoje');
  assert.equal(formatExistenceDuration(new Date(now + 60_000).toISOString(), now), 'Criada hoje');
  assert.equal(formatExistenceDuration(new Date(now - 1 * dayMs).toISOString(), now), '1 dia de existência');
  assert.equal(formatExistenceDuration(new Date(now - 12 * dayMs).toISOString(), now), '12 dias de existência');
  assert.equal(formatExistenceDuration(new Date(now - 30 * dayMs).toISOString(), now), '1 mês de existência');
  assert.equal(formatExistenceDuration(new Date(now - 95 * dayMs).toISOString(), now), '3 meses de existência');
  assert.equal(formatExistenceDuration(new Date(now - 365 * dayMs).toISOString(), now), '1 ano de existência');
  assert.equal(formatExistenceDuration(new Date(now - 400 * dayMs).toISOString(), now), '1 ano e 1 mês de existência');
  assert.equal(formatExistenceDuration(new Date(now - 800 * dayMs).toISOString(), now), '2 anos e 2 meses de existência');
});

function makeAxiosError(
  status: number,
  data?: Record<string, unknown>,
  headers?: Record<string, string>
): AxiosError {
  const axHeaders = new AxiosHeaders(headers);
  return new AxiosError(
    'Request failed',
    'ERR_BAD_REQUEST',
    { headers: axHeaders },
    {},
    {
      status,
      statusText: String(status),
      headers: axHeaders,
      config: { headers: axHeaders },
      data,
    }
  );
}

test('extractDeleteErrorMessage mapeia 429, 403, 409, 400 e erros genéricos', () => {
  assert.equal(
    extractDeleteErrorMessage(makeAxiosError(429, { retryAfterSeconds: 60 })),
    'Muitas tentativas incorretas. Aguarde 60s para tentar novamente.'
  );
  assert.equal(
    extractDeleteErrorMessage(makeAxiosError(429, {}, { 'retry-after': '300' })),
    'Muitas tentativas incorretas. Aguarde 300s para tentar novamente.'
  );
  assert.equal(
    extractDeleteErrorMessage(makeAxiosError(403, { detail: 'Senha atual incorreta.' })),
    'Senha atual incorreta.'
  );
  assert.equal(
    extractDeleteErrorMessage(
      makeAxiosError(409, { detail: 'Não é possível remover o último administrador ativo da plataforma.' })
    ),
    'Não é possível remover o último administrador ativo da plataforma.'
  );
  assert.equal(
    extractDeleteErrorMessage(makeAxiosError(400, { detail: 'E-mail divergente.' })),
    'E-mail divergente.'
  );
  assert.equal(
    extractDeleteErrorMessage(new Error('network down')),
    'Não foi possível remover a conta. Tente novamente.'
  );
});

test('ACCOUNT_DELETION_LOCAL_STORAGE_KEYS cobre todas as chaves de rascunho especificadas', () => {
  const required = [
    'daemon_gm_name',
    'daemon_active_system',
    'daemon_bestiary',
    'daemon_campaign_story',
    'daemon_history_personas',
    'daemon_history_maps',
    'daemon_history_factions',
    'daemon_history_geo',
    'daemon_history_pantheon',
    'daemon_history_photos',
    'character_seen_states',
    'fichanator_feedbacks',
  ];
  for (const key of required) {
    assert.ok(ACCOUNT_DELETION_LOCAL_STORAGE_KEYS.includes(key as never), `Faltou chave ${key}`);
  }
});
