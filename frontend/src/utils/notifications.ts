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

  if (item.type === 'INVITE_RECEIVED') {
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
