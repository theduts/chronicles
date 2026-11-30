import React from 'react';
import { Bell, Mail, X, Check, Loader2 } from 'lucide-react';
import { ActionButton } from './ActionButtons';
import CountBadge from './common/CountBadge';
import { SkeletonBlock } from './ui/Skeleton';
import {
  useNotificationsList,
  useUnreadNotificationCount,
} from '../hooks/useNotifications';
import { useAcceptInvite, useDeclineInvite } from '../hooks/useInvites';
import {
  composeNotificationMessage,
  messagePlainText,
  unreadBadgeLabel,
  CAMPAIGN_FALLBACK,
} from '../utils/notifications';

interface NotificationsBoxProps {
  isOpen: boolean;
  onReview?: (campaignId: string) => void;
}

export default function NotificationsBox({ isOpen, onReview }: NotificationsBoxProps) {
  const { data, isLoading, isError } = useNotificationsList(isOpen);
  const { data: countData, isSuccess: isCountSuccess } = useUnreadNotificationCount(isOpen);
  const unreadCount = isCountSuccess ? countData.unreadCount : 0;

  const items = data ? data.pages.flatMap((page) => page.items) : [];

  const acceptInvite = useAcceptInvite();
  const declineInvite = useDeclineInvite();
  const anyInviteActionPending = acceptInvite.isPending || declineInvite.isPending;
  const acceptingId = acceptInvite.isPending ? acceptInvite.variables?.id : undefined;
  const decliningId = declineInvite.isPending ? declineInvite.variables?.id : undefined;

  return (
    <section
      className="space-y-4 bg-surface-container-low border border-outline-variant/40 p-5 rounded-none"
      aria-labelledby="notifications-heading"
    >
      <h4
        id="notifications-heading"
        className="font-serif text-base text-primary tracking-widest uppercase flex items-center gap-2"
      >
        <Bell className="w-4.5 h-4.5 text-primary" />
        Notificações
        <CountBadge count={unreadCount} inline srLabel={unreadBadgeLabel} />
      </h4>

      <div className="max-h-[60vh] sm:max-h-[420px] overflow-y-auto custom-scrollbar pr-1">
        {isLoading && !data ? (
          <div className="space-y-2">
            <span className="sr-only">Consultando as notificações...</span>
            <SkeletonBlock className="h-16 w-full" />
            <SkeletonBlock className="h-16 w-full" />
            <SkeletonBlock className="h-16 w-full" />
          </div>
        ) : isError ? (
          <p className="text-xs text-on-surface-variant leading-relaxed">
            Não foi possível carregar as notificações. Tente novamente em instantes.
          </p>
        ) : items.length === 0 ? (
          <div className="space-y-1">
            <p className="text-xs font-bold text-on-surface leading-relaxed">
              Nenhuma notificação no momento
            </p>
            <p className="text-xs text-on-surface-variant leading-relaxed">
              Convites, pedidos de revisão e avisos sobre as suas campanhas aparecem aqui.
            </p>
          </div>
        ) : (
          <ul role="list" aria-label="Notificações" className="space-y-2">
            {items.map((item) => {
              const isUnread = !item.read;
              const isActionableInvite =
                item.type === 'INVITE_RECEIVED' && item.actionable && !item.read;
              const isAccepting = acceptingId === item.refId;
              const isDeclining = decliningId === item.refId;
              const isInFlight = isAccepting || isDeclining;
              const segments = composeNotificationMessage(item);
              const plainText = messagePlainText(segments);

              return (
                <li
                  key={item.id}
                  className={`p-4 flex gap-3 transition-opacity duration-200 motion-reduce:transition-none ${
                    isUnread
                      ? 'bg-background/60 border border-outline-variant/20 border-l-2 border-l-primary'
                      : 'bg-background/40 border border-outline-variant/10 opacity-60'
                  }`}
                >
                  <span className="sr-only">{isUnread ? 'Não lida. ' : 'Lida. '}</span>
                  {isInFlight ? (
                    <Loader2 className="w-4 h-4 shrink-0 mt-0.5 animate-spin text-primary" />
                  ) : (
                    <Mail
                      className={`w-4 h-4 shrink-0 mt-0.5 ${
                        isUnread ? 'text-primary' : 'text-outline'
                      }`}
                    />
                  )}
                  <div className="min-w-0 flex-1 flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
                    <p
                      className="font-sans text-xs text-on-surface leading-relaxed break-words line-clamp-3"
                      title={plainText}
                    >
                      {segments.map((seg, idx) =>
                        seg.emphasis === 'proper' ? (
                          <span key={idx} className="font-bold font-serif">
                            {seg.text}
                          </span>
                        ) : seg.emphasis === 'name' ? (
                          <span key={idx} className="font-bold">
                            {seg.text}
                          </span>
                        ) : (
                          seg.text
                        )
                      )}
                    </p>
                    {isActionableInvite && item.refId && (
                      <div className="flex flex-col sm:flex-row gap-2 w-full sm:w-auto shrink-0">
                        <ActionButton
                          icon={isDeclining ? <Loader2 className="w-3.5 h-3.5 shrink-0 animate-spin" /> : X}
                          label="Recusar"
                          variant="outline"
                          size="sm"
                          hideLabelOnMobile={false}
                          className="flex-1 sm:flex-none"
                          disabled={anyInviteActionPending}
                          onClick={() =>
                            declineInvite.mutate({
                              id: item.refId!,
                              campaignName: item.campaignName ?? CAMPAIGN_FALLBACK,
                            })
                          }
                        />
                        <ActionButton
                          icon={isAccepting ? <Loader2 className="w-3.5 h-3.5 shrink-0 animate-spin" /> : Check}
                          label="Aceitar"
                          variant="primary"
                          size="sm"
                          hideLabelOnMobile={false}
                          className="flex-1 sm:flex-none"
                          disabled={anyInviteActionPending}
                          onClick={() =>
                            acceptInvite.mutate({
                              id: item.refId!,
                              campaignName: item.campaignName ?? CAMPAIGN_FALLBACK,
                            })
                          }
                        />
                      </div>
                    )}
                  </div>
                </li>
              );
            })}
          </ul>
        )}
      </div>
    </section>
  );
}
