import { useInfiniteQuery, useQuery } from '@tanstack/react-query';
import { api } from '../services/api';
import { NotificationPage, UnreadCount } from '../utils/notifications';

export const NOTIFICATIONS_KEY = ['notifications'] as const;
export const NOTIFICATIONS_COUNT_KEY = [...NOTIFICATIONS_KEY, 'count'] as const;
export const NOTIFICATIONS_LIST_KEY = [...NOTIFICATIONS_KEY, 'list'] as const;
export const NOTIFICATIONS_POLL_MS = 60_000;

export function useUnreadNotificationCount(enabled = true) {
  return useQuery<UnreadCount>({
    queryKey: NOTIFICATIONS_COUNT_KEY,
    queryFn: async () => {
      const response = await api.get<UnreadCount>('/notifications/unread-count', {
        skipGlobalErrorToast: true,
      });
      return response.data;
    },
    enabled,
    refetchInterval: NOTIFICATIONS_POLL_MS,
    refetchOnWindowFocus: true,
  });
}

export function useNotificationsList(isOpen: boolean) {
  return useInfiniteQuery<NotificationPage>({
    queryKey: NOTIFICATIONS_LIST_KEY,
    initialPageParam: null as string | null,
    queryFn: async ({ pageParam }) => {
      const response = await api.get<NotificationPage>('/notifications', {
        params: pageParam ? { cursor: pageParam } : {},
        skipGlobalErrorToast: true,
      });
      return response.data;
    },
    getNextPageParam: (lastPage) => lastPage.nextCursor ?? undefined,
    enabled: isOpen,
    refetchInterval: isOpen ? NOTIFICATIONS_POLL_MS : false,
    refetchOnWindowFocus: true,
  });
}
