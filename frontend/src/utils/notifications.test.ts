import { test } from 'node:test';
import assert from 'node:assert/strict';
import {
  composeNotificationMessage,
  messagePlainText,
  unreadBadgeLabel,
  formatFullDate,
  formatRelativeTime,
  markReadInPages,
  markAllInfoReadInPages,
  flattenDedupe,
  applyReadToCount,
} from './notifications.ts';
import type { NotificationItem, NotificationPage, NotificationType, UnreadCount } from './notifications.ts';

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

test('composeNotificationMessage para PLAYER_JOINED, PLAYER_LEFT e INVITE_RECEIVED', () => {
  const joined = createMockItem({
    type: 'PLAYER_JOINED',
    actorName: 'Ana',
    campaignName: 'Sombras',
  });
  assert.equal(messagePlainText(composeNotificationMessage(joined)), 'Ana entrou na campanha Sombras.');

  const left = createMockItem({
    type: 'PLAYER_LEFT',
    actorName: 'Bia',
    campaignName: 'Sombras',
  });
  assert.equal(messagePlainText(composeNotificationMessage(left)), 'Bia saiu da campanha Sombras.');

  const received = createMockItem({
    type: 'INVITE_RECEIVED',
    actorName: 'Bruno',
    campaignName: 'Sombras',
  });
  assert.equal(messagePlainText(composeNotificationMessage(received)), 'Mestre Bruno convidou você para a campanha Sombras.');
});

test('composeNotificationMessage para REVIEW_REQUESTED, REVIEW_APPROVED e REVIEW_REJECTED com Mestre e Administrador', () => {
  const req = createMockItem({
    type: 'REVIEW_REQUESTED',
    actorName: 'Bia',
    characterName: 'Kael',
    campaignName: 'Sombras',
  });
  assert.equal(
    messagePlainText(composeNotificationMessage(req)),
    'Bia solicitou mudança no personagem Kael. Campanha Sombras.'
  );

  const approvedDm = createMockItem({
    type: 'REVIEW_APPROVED',
    actorName: 'Bruno',
    characterName: 'Kael',
    actorIsAdmin: false,
  });
  assert.equal(
    messagePlainText(composeNotificationMessage(approvedDm)),
    'Mestre Bruno aprovou a alteração em Kael.'
  );

  const approvedAdmin = createMockItem({
    type: 'REVIEW_APPROVED',
    actorName: null,
    characterName: 'Kael',
    actorIsAdmin: true,
  });
  assert.equal(
    messagePlainText(composeNotificationMessage(approvedAdmin)),
    'Administrador aprovou a alteração em Kael.'
  );

  const rejectedDm = createMockItem({
    type: 'REVIEW_REJECTED',
    actorName: 'Bruno',
    characterName: 'Kael',
    actorIsAdmin: false,
  });
  assert.equal(
    messagePlainText(composeNotificationMessage(rejectedDm)),
    'Mestre Bruno recusou a alteração em Kael.'
  );

  const rejectedAdmin = createMockItem({
    type: 'REVIEW_REJECTED',
    actorName: null,
    characterName: 'Kael',
    actorIsAdmin: true,
  });
  assert.equal(
    messagePlainText(composeNotificationMessage(rejectedAdmin)),
    'Administrador recusou a alteração em Kael.'
  );
});

test('composeNotificationMessage para PLAYER_REMOVED e PORTRAIT_REMOVED com Mestre e Administrador', () => {
  const removedDm = createMockItem({
    type: 'PLAYER_REMOVED',
    campaignName: 'Sombras',
    actorIsAdmin: false,
  });
  assert.equal(
    messagePlainText(composeNotificationMessage(removedDm)),
    'Você foi removido da campanha Sombras.'
  );

  const removedAdmin = createMockItem({
    type: 'PLAYER_REMOVED',
    campaignName: 'Sombras',
    actorIsAdmin: true,
  });
  assert.equal(
    messagePlainText(composeNotificationMessage(removedAdmin)),
    'Você foi removido da campanha Sombras por um administrador.'
  );

  const portraitDm = createMockItem({
    type: 'PORTRAIT_REMOVED',
    characterName: 'Kael',
    actorName: 'Bruno',
    actorIsAdmin: false,
  });
  assert.equal(
    messagePlainText(composeNotificationMessage(portraitDm)),
    'O retrato de Kael foi removido pelo Mestre Bruno.'
  );

  const portraitAdmin = createMockItem({
    type: 'PORTRAIT_REMOVED',
    characterName: 'Kael',
    actorName: null,
    actorIsAdmin: true,
  });
  assert.equal(
    messagePlainText(composeNotificationMessage(portraitAdmin)),
    'O retrato de Kael foi removido por um administrador.'
  );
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

  const portraitNullActor = createMockItem({
    type: 'PORTRAIT_REMOVED',
    characterName: 'Kael',
    actorName: null,
    actorIsAdmin: false,
  });
  assert.equal(
    messagePlainText(composeNotificationMessage(portraitNullActor)),
    'O retrato de Kael foi removido pelo Mestre.'
  );

  const approvedNullActor = createMockItem({
    type: 'REVIEW_APPROVED',
    characterName: 'Kael',
    actorName: null,
    actorIsAdmin: false,
  });
  assert.equal(
    messagePlainText(composeNotificationMessage(approvedNullActor)),
    'O Mestre aprovou a alteração em Kael.'
  );
});

test('formatRelativeTime respeita as fronteiras de tempo relativo', () => {
  const base = new Date('2026-10-15T12:00:00Z').getTime();

  // 30s atrás -> 'agora'
  const t30s = new Date(base - 30 * 1000).toISOString();
  assert.equal(formatRelativeTime(t30s, base), 'agora');

  // futuro -> 'agora'
  const tFuture = new Date(base + 10 * 1000).toISOString();
  assert.equal(formatRelativeTime(tFuture, base), 'agora');

  // 5 min -> 'há 5 min'
  const t5min = new Date(base - 5 * 60 * 1000).toISOString();
  assert.equal(formatRelativeTime(t5min, base), 'há 5 min');

  // 3 h -> 'há 3 h'
  const t3h = new Date(base - 3 * 3600 * 1000).toISOString();
  assert.equal(formatRelativeTime(t3h, base), 'há 3 h');

  // 2 d -> 'há 2 d'
  const t2d = new Date(base - 2 * 86400 * 1000).toISOString();
  assert.equal(formatRelativeTime(t2d, base), 'há 2 d');

  // 7 d -> 'há 7 d'
  const t7d = new Date(base - 7 * 86400 * 1000).toISOString();
  assert.equal(formatRelativeTime(t7d, base), 'há 7 d');

  // 8 d -> formato completo
  const t8d = new Date(base - 8 * 86400 * 1000).toISOString();
  assert.equal(formatRelativeTime(t8d, base), formatFullDate(t8d));
});

test('markReadInPages atualiza apenas os itens especificados sem mutar os originais e preserva a ordem', () => {
  const page1: NotificationPage = {
    items: [
      createMockItem({ id: '1', read: false }),
      createMockItem({ id: '2', read: false }),
    ],
    nextCursor: 'c1',
  };
  const page2: NotificationPage = {
    items: [
      createMockItem({ id: '3', read: false }),
      createMockItem({ id: '4', read: true }),
    ],
    nextCursor: null,
  };

  const pages = [page1, page2];
  const updated = markReadInPages(pages, new Set(['2', '3']));

  // Entrada original não foi mutada
  assert.equal(page1.items[1].read, false);
  assert.equal(page2.items[0].read, false);

  // Nova estrutura reflete a alteração
  assert.equal(updated[0].items[0].read, false);
  assert.equal(updated[0].items[1].read, true);
  assert.equal(updated[1].items[0].read, true);
  assert.equal(updated[1].items[1].read, true);
  assert.deepEqual(
    updated[0].items.map((i) => i.id),
    ['1', '2']
  );
});

test('markAllInfoReadInPages marca como lido somente informativos não lidos', () => {
  const pages: NotificationPage[] = [
    {
      items: [
        createMockItem({ id: 'info-1', type: 'PLAYER_JOINED', actionable: false, read: false }),
        createMockItem({ id: 'action-1', type: 'INVITE_RECEIVED', actionable: true, read: false }),
        createMockItem({ id: 'info-2', type: 'PLAYER_LEFT', actionable: false, read: true }),
      ],
      nextCursor: null,
    },
  ];

  const updated = markAllInfoReadInPages(pages);
  assert.equal(updated[0].items[0].read, true);
  assert.equal(updated[0].items[1].read, false); // acionável permanece não lido
  assert.equal(updated[0].items[2].read, true);
});

test('flattenDedupe remove ids duplicados mantendo a primeira ocorrência', () => {
  const pages: NotificationPage[] = [
    {
      items: [
        createMockItem({ id: '1', read: false }),
        createMockItem({ id: '2', read: false }),
      ],
      nextCursor: 'c1',
    },
    {
      items: [
        createMockItem({ id: '2', read: true }), // duplicado da página 1
        createMockItem({ id: '3', read: false }),
      ],
      nextCursor: null,
    },
  ];

  const flat = flattenDedupe(pages);
  assert.equal(flat.length, 3);
  assert.equal(flat[0].id, '1');
  assert.equal(flat[1].id, '2');
  assert.equal(flat[1].read, false); // manteve a primeira ocorrência
  assert.equal(flat[2].id, '3');
});

test('applyReadToCount subtrai e não deixa contador negativo', () => {
  const initial: UnreadCount = { unreadCount: 3, unreadInfoCount: 2 };
  const step1 = applyReadToCount(initial, 1, 1);
  assert.deepEqual(step1, { unreadCount: 2, unreadInfoCount: 1 });

  const floorTest = applyReadToCount(step1, 5, 5);
  assert.deepEqual(floorTest, { unreadCount: 0, unreadInfoCount: 0 });
});

test('unreadBadgeLabel formata singular e plural de notificações não lidas', () => {
  assert.equal(unreadBadgeLabel(1), '1 notificação não lida');
  assert.equal(unreadBadgeLabel(3), '3 notificações não lidas');
  assert.equal(unreadBadgeLabel(0), '0 notificações não lidas');
});
