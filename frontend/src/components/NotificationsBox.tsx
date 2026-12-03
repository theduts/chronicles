import React, { useEffect, useRef } from 'react';
import {
  Bell,
  Mail,
  ClipboardList,
  CheckCircle2,
  XCircle,
  UserMinus,
  ImageOff,
  UserPlus,
  LogOut,
  UserX,
  Check,
  CheckCheck,
  Eye,
  X,
  Loader2,
} from 'lucide-react';
import { ActionButton } from './ActionButtons';
import CountBadge from './common/CountBadge';
import { SkeletonBlock } from './ui/Skeleton';
import {
  useNotificationsList,
  useUnreadNotificationCount,
  useMarkNotificationRead,
  useMarkAllNotificationsRead,
} from '../hooks/useNotifications';
import { useAcceptInvite, useDeclineInvite } from '../hooks/useInvites';
import {
  composeNotificationMessage,
  messagePlainText,
  unreadBadgeLabel,
  formatFullDate,
  formatRelativeTime,
  flattenDedupe,
  CAMPAIGN_FALLBACK,
  NotificationItem,
  NotificationType,
} from '../utils/notifications';

interface NotificationsBoxProps {
  isOpen: boolean;
  onReview?: (campaignId: string) => void;
  reviewingCampaignId?: string | null;
}

function getNotificationIcon(type: NotificationType) {
  switch (type) {
    case 'INVITE_RECEIVED':
      return Mail;
    case 'REVIEW_REQUESTED':
      return ClipboardList;
    case 'REVIEW_APPROVED':
      return CheckCircle2;
    case 'REVIEW_REJECTED':
      return XCircle;
    case 'PLAYER_REMOVED':
      return UserMinus;
    case 'PORTRAIT_REMOVED':
      return ImageOff;
    case 'PLAYER_JOINED':
      return UserPlus;
    case 'PLAYER_LEFT':
      return LogOut;
    case 'INVITE_DECLINED':
      return UserX;
    default:
      return Bell;
  }
}

export default function NotificationsBox({
  isOpen,
  onReview,
  reviewingCampaignId,
}: NotificationsBoxProps) {
  const {
    data,
    isLoading,
    isError,
    refetch,
    hasNextPage,
    fetchNextPage,
    isFetchingNextPage,
    isFetchNextPageError,
  } = useNotificationsList(isOpen);

  const { data: countData, isSuccess: isCountSuccess } = useUnreadNotificationCount(isOpen);
  const unreadCount = isCountSuccess ? countData.unreadCount : 0;
  const unreadInfoCount = isCountSuccess ? countData.unreadInfoCount : 0;

  const markRead = useMarkNotificationRead();
  const markAllRead = useMarkAllNotificationsRead();
  const isMarkingAny = markRead.isPending || markAllRead.isPending;
  const markingLockRef = useRef(false);

  const scrollContainerRef = useRef<HTMLDivElement>(null);
  const sentinelRef = useRef<HTMLLIElement>(null);

  const acceptInvite = useAcceptInvite();
  const declineInvite = useDeclineInvite();
  const anyInviteActionPending = acceptInvite.isPending || declineInvite.isPending;
  const acceptingId = acceptInvite.isPending ? acceptInvite.variables?.id : undefined;
  const decliningId = declineInvite.isPending ? declineInvite.variables?.id : undefined;

  const items: NotificationItem[] = data ? flattenDedupe(data.pages) : [];

  useEffect(() => {
    if (!isOpen || !hasNextPage || isFetchingNextPage || isFetchNextPageError) return;

    const observer = new IntersectionObserver(
      (entries) => {
        if (entries[0]?.isIntersecting) {
          fetchNextPage();
        }
      },
      {
        root: scrollContainerRef.current,
        rootMargin: '0px 0px 120px 0px',
      }
    );

    const el = sentinelRef.current;
    if (el) observer.observe(el);

    return () => {
      if (el) observer.unobserve(el);
      observer.disconnect();
    };
  }, [isOpen, hasNextPage, isFetchingNextPage, isFetchNextPageError, fetchNextPage]);

  const handleMarkRead = (item: NotificationItem) => {
    if (isMarkingAny || markingLockRef.current) return;
    markingLockRef.current = true;
    markRead.mutate(item, {
      onSettled: () => {
        markingLockRef.current = false;
      },
    });
  };

  const handleMarkAll = () => {
    if (isMarkingAny || markingLockRef.current) return;
    markingLockRef.current = true;
    markAllRead.mutate(undefined, {
      onSettled: () => {
        markingLockRef.current = false;
        scrollContainerRef.current?.focus();
      },
    });
  };

  return (
    <section
      className="space-y-4 bg-surface-container-low border border-outline-variant/40 p-5 rounded-none"
      aria-labelledby="notifications-heading"
    >
      <div className="flex items-center justify-between gap-2 flex-wrap">
        <h4
          id="notifications-heading"
          className="font-serif text-base text-primary tracking-widest uppercase flex items-center gap-2"
        >
          <Bell className="w-4.5 h-4.5 text-primary" />
          Notificações
          <CountBadge count={unreadCount} inline srLabel={unreadBadgeLabel} />
        </h4>

        <ActionButton
          icon={CheckCheck}
          label="Marcar todas como lidas"
          variant="primary-ghost"
          size="sm"
          hideLabelOnMobile={false}
          disabled={!countData || unreadInfoCount === 0 || isMarkingAny}
          onClick={handleMarkAll}
        />
      </div>

      <div
        ref={scrollContainerRef}
        tabIndex={-1}
        className="max-h-[60vh] sm:max-h-[420px] overflow-y-auto custom-scrollbar pr-1 outline-none"
      >
        {isLoading && !data ? (
          <div className="space-y-2">
            <span className="sr-only">Consultando as notificações...</span>
            <SkeletonBlock className="h-16 w-full" />
            <SkeletonBlock className="h-16 w-full" />
            <SkeletonBlock className="h-16 w-full" />
          </div>
        ) : isError && !data ? (
          <div className="space-y-2 py-2">
            <p className="text-xs text-on-surface-variant leading-relaxed">
              Não foi possível carregar as notificações. Tente novamente em instantes.
            </p>
            <ActionButton
              label="Tentar de novo"
              variant="outline"
              size="sm"
              onClick={() => refetch()}
            />
          </div>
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
              const isActionableReview =
                item.type === 'REVIEW_REQUESTED' && item.actionable && !item.read;
              const isInformationalUnread = !item.actionable && !item.read;

              const isAccepting = acceptingId === item.refId;
              const isDeclining = decliningId === item.refId;
              const isInFlight = isAccepting || isDeclining;

              const Icon = getNotificationIcon(item.type);
              const segments = composeNotificationMessage(item);
              const plainText = messagePlainText(segments);

              return (
                <li
                  key={item.id}
                  onClick={() => {
                    if (isInformationalUnread && !isMarkingAny) {
                      handleMarkRead(item);
                    }
                  }}
                  className={`p-4 flex gap-3 transition-opacity duration-200 motion-reduce:transition-none ${
                    isInformationalUnread ? 'cursor-pointer hover:bg-background/80' : ''
                  } ${
                    isUnread
                      ? 'bg-background/60 border border-outline-variant/20 border-l-2 border-l-primary'
                      : 'bg-background/40 border border-outline-variant/10 opacity-60'
                  }`}
                >
                  <span className="sr-only">{isUnread ? 'Não lida. ' : 'Lida. '}</span>
                  {isInFlight ? (
                    <Loader2 className="w-4 h-4 shrink-0 mt-0.5 animate-spin text-primary" />
                  ) : (
                    <Icon
                      className={`w-4 h-4 shrink-0 mt-0.5 ${
                        isUnread ? 'text-primary' : 'text-outline'
                      }`}
                    />
                  )}
                  <div className="min-w-0 flex-1 flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
                    <div className="min-w-0 flex-1 space-y-1">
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
                      <time
                        dateTime={item.createdAt}
                        title={formatFullDate(item.createdAt)}
                        className="font-sans text-micro font-bold uppercase tracking-widest text-on-surface-variant block"
                      >
                        {formatRelativeTime(item.createdAt)}
                      </time>
                    </div>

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
                          onClick={(e) => {
                            e.stopPropagation();
                            declineInvite.mutate({
                              id: item.refId!,
                              campaignName: item.campaignName ?? CAMPAIGN_FALLBACK,
                            });
                          }}
                        />
                        <ActionButton
                          icon={isAccepting ? <Loader2 className="w-3.5 h-3.5 shrink-0 animate-spin" /> : Check}
                          label="Aceitar"
                          variant="primary"
                          size="sm"
                          hideLabelOnMobile={false}
                          className="flex-1 sm:flex-none"
                          disabled={anyInviteActionPending}
                          onClick={(e) => {
                            e.stopPropagation();
                            acceptInvite.mutate({
                              id: item.refId!,
                              campaignName: item.campaignName ?? CAMPAIGN_FALLBACK,
                            });
                          }}
                        />
                      </div>
                    )}

                    {isActionableReview && (
                      <div className="flex gap-2 w-full sm:w-auto shrink-0">
                        <ActionButton
                          icon={
                            reviewingCampaignId === item.campaignId ? (
                              <Loader2 className="w-3.5 h-3.5 shrink-0 animate-spin" />
                            ) : (
                              Eye
                            )
                          }
                          label="Revisar"
                          variant="primary"
                          size="sm"
                          hideLabelOnMobile={false}
                          className="flex-1 sm:flex-none"
                          disabled={reviewingCampaignId != null}
                          onClick={(e) => {
                            e.stopPropagation();
                            if (item.campaignId && onReview) {
                              onReview(item.campaignId);
                            }
                          }}
                        />
                      </div>
                    )}

                    {isInformationalUnread && (
                      <div className="flex items-center justify-end shrink-0">
                        <ActionButton
                          icon={Check}
                          variant="ghost"
                          size="icon"
                          aria-label="Marcar como lida"
                          title="Marcar como lida"
                          className="w-11 h-11 sm:w-8 sm:h-8 shrink-0 text-on-surface-variant hover:text-primary"
                          disabled={isMarkingAny}
                          onClick={(e) => {
                            e.stopPropagation();
                            handleMarkRead(item);
                          }}
                        />
                      </div>
                    )}
                  </div>
                </li>
              );
            })}

            <li ref={sentinelRef} aria-hidden="true" className="h-[1px]" />

            {isFetchingNextPage && (
              <li
                aria-live="polite"
                className="flex items-center justify-center gap-2 py-2 text-caption italic text-on-surface-variant"
              >
                <Loader2 className="w-3.5 h-3.5 animate-spin text-primary" />
                Carregando mais notificações...
              </li>
            )}

            {isFetchNextPageError && (
              <li className="flex flex-col sm:flex-row items-center justify-between gap-2 p-3 bg-background/30 border border-outline-variant/20">
                <span className="text-caption text-on-surface-variant">
                  Não foi possível carregar mais.
                </span>
                <ActionButton
                  label="Tentar de novo"
                  variant="outline"
                  size="sm"
                  onClick={() => fetchNextPage()}
                />
              </li>
            )}
          </ul>
        )}
      </div>
    </section>
  );
}
