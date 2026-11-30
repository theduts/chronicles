import { test } from 'node:test';
import assert from 'node:assert/strict';
import {
  composeNotificationMessage,
  messagePlainText,
  unreadBadgeLabel,
} from './notifications.ts';
import type { NotificationItem, NotificationType } from './notifications.ts';

function createMockItem(overrides: Partial<NotificationItem> = {}): NotificationItem {
  return {
    id: 'notif-1',
    type: 'INVITE_RECEIVED',
    read: false,
    actionable: true,
    createdAt: new Date().toISOString(),
    campaignId: 'camp-1',
    campaignName: 'Sombras',
    actorName: 'Bruno',
    actorIsAdmin: false,
    characterName: null,
    refId: 'ref-1',
    ...overrides,
  };
}

test('composeNotificationMessage para INVITE_DECLINED gera segmentos e texto esperado', () => {
  const item = createMockItem({
    type: 'INVITE_DECLINED',
    actorName: 'Ana',
    campaignName: 'Sombras',
  });
  const segments = composeNotificationMessage(item);
  assert.equal(messagePlainText(segments), 'Ana recusou o convite para a campanha Sombras.');
  assert.deepEqual(segments, [
    { text: 'Ana', emphasis: 'name' },
    { text: ' recusou o convite para a campanha ' },
    { text: 'Sombras', emphasis: 'proper' },
    { text: '.' },
  ]);
});

test('composeNotificationMessage para PLAYER_JOINED e INVITE_RECEIVED gera mensagens corretas', () => {
  const joined = createMockItem({
    type: 'PLAYER_JOINED',
    actorName: 'Ana',
    campaignName: 'Sombras',
  });
  assert.equal(messagePlainText(composeNotificationMessage(joined)), 'Ana entrou na campanha Sombras.');

  const received = createMockItem({
    type: 'INVITE_RECEIVED',
    actorName: 'Bruno',
    campaignName: 'Sombras',
  });
  assert.equal(messagePlainText(composeNotificationMessage(received)), 'Mestre Bruno convidou você para a campanha Sombras.');
});

test('nomes nulos usam fallbacks e nunca contêm "null" ou "undefined"', () => {
  const types: NotificationType[] = [
    'INVITE_RECEIVED',
    'INVITE_DECLINED',
    'PLAYER_JOINED',
    'PLAYER_LEFT',
    'PLAYER_REMOVED',
    'REVIEW_REQUESTED',
    'REVIEW_APPROVED',
    'REVIEW_REJECTED',
    'PORTRAIT_REMOVED',
  ];

  for (const type of types) {
    const item = createMockItem({
      type,
      actorName: null,
      campaignName: null,
      characterName: null,
    });
    const text = messagePlainText(composeNotificationMessage(item));
    assert.equal(text.includes('null'), false, `Type ${type} contem "null": ${text}`);
    assert.equal(text.includes('undefined'), false, `Type ${type} contem "undefined": ${text}`);
  }

  const declinedFallback = createMockItem({
    type: 'INVITE_DECLINED',
    actorName: null,
    campaignName: null,
  });
  assert.equal(
    messagePlainText(composeNotificationMessage(declinedFallback)),
    'Um usuário recusou o convite para a campanha uma campanha.'
  );
});

test('unreadBadgeLabel formata singular e plural de notificações não lidas', () => {
  assert.equal(unreadBadgeLabel(1), '1 notificação não lida');
  assert.equal(unreadBadgeLabel(3), '3 notificações não lidas');
  assert.equal(unreadBadgeLabel(0), '0 notificações não lidas');
});
