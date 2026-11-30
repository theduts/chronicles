export type NotificationType =
  | 'INVITE_RECEIVED'
  | 'INVITE_DECLINED'
  | 'PLAYER_JOINED'
  | 'PLAYER_LEFT'
  | 'PLAYER_REMOVED'
  | 'REVIEW_REQUESTED'
  | 'REVIEW_APPROVED'
  | 'REVIEW_REJECTED'
  | 'PORTRAIT_REMOVED';

export interface NotificationItem {
  id: string;
  type: NotificationType;
  read: boolean;
  actionable: boolean;
  createdAt: string;
  campaignId: string | null;
  campaignName: string | null;
  actorName: string | null;
  actorIsAdmin: boolean;
  characterName: string | null;
  refId: string | null;
}

export interface NotificationPage {
  items: NotificationItem[];
  nextCursor: string | null;
}

export interface UnreadCount {
  unreadCount: number;
  unreadInfoCount: number;
}

export interface MessageSegment {
  text: string;
  emphasis?: 'name' | 'proper';
}

export const ACTOR_FALLBACK = 'Um usuário';
export const CHARACTER_FALLBACK = 'um personagem';
export const CAMPAIGN_FALLBACK = 'uma campanha';

export function composeNotificationMessage(item: NotificationItem): MessageSegment[] {
  const actor = item.actorName ?? ACTOR_FALLBACK;
  const campaign = item.campaignName ?? CAMPAIGN_FALLBACK;
  const character = item.characterName ?? CHARACTER_FALLBACK;

  if (item.type === 'INVITE_RECEIVED') {
    if (!item.actorName) {
      return [
        { text: 'O Mestre convidou você para a campanha ' },
        { text: campaign, emphasis: 'proper' },
        { text: '.' },
      ];
    }
    return [
      { text: 'Mestre ' },
      { text: actor, emphasis: 'name' },
      { text: ' convidou você para a campanha ' },
      { text: campaign, emphasis: 'proper' },
      { text: '.' },
    ];
  }

  if (item.type === 'INVITE_DECLINED') {
    return [
      { text: actor, emphasis: 'name' },
      { text: ' recusou o convite para a campanha ' },
      { text: campaign, emphasis: 'proper' },
      { text: '.' },
    ];
  }

  if (item.type === 'PLAYER_JOINED') {
    return [
      { text: actor, emphasis: 'name' },
      { text: ' entrou na campanha ' },
      { text: campaign, emphasis: 'proper' },
      { text: '.' },
    ];
  }

  if (item.type === 'PLAYER_LEFT') {
    return [
      { text: actor, emphasis: 'name' },
      { text: ' saiu da campanha ' },
      { text: campaign, emphasis: 'proper' },
      { text: '.' },
    ];
  }

  if (item.type === 'PLAYER_REMOVED') {
    if (item.actorIsAdmin) {
      return [
        { text: 'Você foi removido da campanha ' },
        { text: campaign, emphasis: 'proper' },
        { text: ' por um ' },
        { text: 'administrador', emphasis: 'name' },
        { text: '.' },
      ];
    }
    return [
      { text: 'Você foi removido da campanha ' },
      { text: campaign, emphasis: 'proper' },
      { text: '.' },
    ];
  }

  if (item.type === 'PORTRAIT_REMOVED') {
    if (item.actorIsAdmin) {
      return [
        { text: 'O retrato de ' },
        { text: character, emphasis: 'proper' },
        { text: ' foi removido por um ' },
        { text: 'administrador', emphasis: 'name' },
        { text: '.' },
      ];
    }
    if (!item.actorName) {
      return [
        { text: 'O retrato de ' },
        { text: character, emphasis: 'proper' },
        { text: ' foi removido pelo Mestre.' },
      ];
    }
    return [
      { text: 'O retrato de ' },
      { text: character, emphasis: 'proper' },
      { text: ' foi removido pelo Mestre ' },
      { text: actor, emphasis: 'name' },
      { text: '.' },
    ];
  }

  if (item.type === 'REVIEW_REQUESTED') {
    return [
      { text: actor, emphasis: 'name' },
      { text: ' solicitou mudança no personagem ' },
      { text: character, emphasis: 'proper' },
      { text: '. Campanha ' },
      { text: campaign, emphasis: 'proper' },
      { text: '.' },
    ];
  }

  if (item.type === 'REVIEW_APPROVED') {
    if (item.actorIsAdmin) {
      return [
        { text: 'Administrador', emphasis: 'name' },
        { text: ' aprovou a alteração em ' },
        { text: character, emphasis: 'proper' },
        { text: '.' },
      ];
    }
    if (!item.actorName) {
      return [
        { text: 'O Mestre aprovou a alteração em ' },
        { text: character, emphasis: 'proper' },
        { text: '.' },
      ];
    }
    return [
      { text: 'Mestre ' },
      { text: actor, emphasis: 'name' },
      { text: ' aprovou a alteração em ' },
      { text: character, emphasis: 'proper' },
      { text: '.' },
    ];
  }

  if (item.type === 'REVIEW_REJECTED') {
    if (item.actorIsAdmin) {
      return [
        { text: 'Administrador', emphasis: 'name' },
        { text: ' recusou a alteração em ' },
        { text: character, emphasis: 'proper' },
        { text: '.' },
      ];
    }
    if (!item.actorName) {
      return [
        { text: 'O Mestre recusou a alteração em ' },
        { text: character, emphasis: 'proper' },
        { text: '.' },
      ];
    }
    return [
      { text: 'Mestre ' },
      { text: actor, emphasis: 'name' },
      { text: ' recusou a alteração em ' },
      { text: character, emphasis: 'proper' },
      { text: '.' },
    ];
  }

  return [
    { text: 'Nova atividade na campanha ' },
    { text: campaign, emphasis: 'proper' },
    { text: '.' },
  ];
}

export function messagePlainText(segments: MessageSegment[]): string {
  return segments.map((s) => s.text).join('');
}

export function unreadBadgeLabel(n: number): string {
  return n === 1 ? '1 notificação não lida' : `${n} notificações não lidas`;
}

export function formatFullDate(iso: string): string {
  return new Date(iso).toLocaleString('pt-BR', { dateStyle: 'short', timeStyle: 'short' });
}

export function formatRelativeTime(iso: string, now: number = Date.now()): string {
  const time = new Date(iso).getTime();
  const diffMs = now - time;
  const diffSec = Math.floor(diffMs / 1000);

  if (diffSec < 60) {
    return 'agora';
  }

  const diffMin = Math.floor(diffSec / 60);
  if (diffMin < 60) {
    return `há ${diffMin} min`;
  }

  const diffHours = Math.floor(diffMin / 60);
  if (diffHours < 24) {
    return `há ${diffHours} h`;
  }

  const diffDays = Math.floor(diffHours / 24);
  if (diffDays <= 7) {
    return `há ${diffDays} d`;
  }

  return formatFullDate(iso);
}

export function markReadInPages(pages: NotificationPage[], ids: Set<string>): NotificationPage[] {
  return pages.map((page) => ({
    ...page,
    items: page.items.map((item) => {
      if (ids.has(item.id) && !item.read) {
        return { ...item, read: true };
      }
      return item;
    }),
  }));
}

export function markAllInfoReadInPages(pages: NotificationPage[]): NotificationPage[] {
  return pages.map((page) => ({
    ...page,
    items: page.items.map((item) => {
      if (!item.actionable && !item.read) {
        return { ...item, read: true };
      }
      return item;
    }),
  }));
}

export function flattenDedupe(pages: NotificationPage[]): NotificationItem[] {
  const seen = new Set<string>();
  const result: NotificationItem[] = [];

  for (const page of pages) {
    for (const item of page.items) {
      if (!seen.has(item.id)) {
        seen.add(item.id);
        result.push(item);
      }
    }
  }

  return result;
}

export function applyReadToCount(
  count: UnreadCount,
  unreadToSubtract: number,
  infoToSubtract: number
): UnreadCount {
  return {
    unreadCount: Math.max(0, count.unreadCount - unreadToSubtract),
    unreadInfoCount: Math.max(0, count.unreadInfoCount - infoToSubtract),
  };
}
