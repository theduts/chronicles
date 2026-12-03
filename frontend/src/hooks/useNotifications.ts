import {
  InfiniteData,
  useInfiniteQuery,
  useMutation,
  useQuery,
  useQueryClient,
} from '@tanstack/react-query';
import axios from 'axios';
import { toast } from 'sonner';
import { api } from '../services/api';
import {
  applyReadToCount,
  markAllInfoReadInPages,
  markReadInPages,
  NotificationItem,
  NotificationPage,
  UnreadCount,
} from '../utils/notifications';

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

export function useMarkNotificationRead() {
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: async (item: NotificationItem) => {
      await api.patch(`/notifications/${item.id}/read`, undefined, {
        skipGlobalErrorToast: true,
      });
    },
    onMutate: async (item: NotificationItem) => {
      await queryClient.cancelQueries({ queryKey: NOTIFICATIONS_KEY });

      const previousLists = queryClient.getQueriesData<InfiniteData<NotificationPage>>({
        queryKey: NOTIFICATIONS_LIST_KEY,
      });
      const previousCount = queryClient.getQueryData<UnreadCount>(NOTIFICATIONS_COUNT_KEY);

      queryClient.setQueriesData<InfiniteData<NotificationPage>>(
        { queryKey: NOTIFICATIONS_LIST_KEY },
        (old) => {
          if (!old) return old;
          return {
            ...old,
            pages: markReadInPages(old.pages, new Set([item.id])),
          };
        }
      );

      if (!item.read) {
        queryClient.setQueryData<UnreadCount>(NOTIFICATIONS_COUNT_KEY, (old) =>
          old ? applyReadToCount(old, 1, 1) : old
        );
      }

      return { previousLists, previousCount };
    },
    onError: (err, _item, context) => {
      if (context?.previousLists) {
        for (const [key, data] of context.previousLists) {
          queryClient.setQueryData(key, data);
        }
      }
      if (context?.previousCount) {
        queryClient.setQueryData(NOTIFICATIONS_COUNT_KEY, context.previousCount);
      }
      queryClient.invalidateQueries({ queryKey: NOTIFICATIONS_LIST_KEY });
      if (!axios.isAxiosError(err) || err.response?.status !== 401) {
        toast.error('Não foi possível marcar como lida. Tente novamente.');
      }
    },
    onSettled: () => {
      queryClient.invalidateQueries({ queryKey: NOTIFICATIONS_COUNT_KEY });
    },
  });
}

export function useMarkAllNotificationsRead() {
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: async () => {
      await api.post('/notifications/read-all', undefined, {
        skipGlobalErrorToast: true,
      });
    },
    onMutate: async () => {
      await queryClient.cancelQueries({ queryKey: NOTIFICATIONS_KEY });

      const previousLists = queryClient.getQueriesData<InfiniteData<NotificationPage>>({
        queryKey: NOTIFICATIONS_LIST_KEY,
      });
      const previousCount = queryClient.getQueryData<UnreadCount>(NOTIFICATIONS_COUNT_KEY);

      queryClient.setQueriesData<InfiniteData<NotificationPage>>(
        { queryKey: NOTIFICATIONS_LIST_KEY },
        (old) => {
          if (!old) return old;
          return {
            ...old,
            pages: markAllInfoReadInPages(old.pages),
          };
        }
      );

      queryClient.setQueryData<UnreadCount>(NOTIFICATIONS_COUNT_KEY, (old) =>
        old
          ? {
              unreadCount: Math.max(0, old.unreadCount - old.unreadInfoCount),
              unreadInfoCount: 0,
            }
          : old
      );

      return { previousLists, previousCount };
    },
    onError: (err, _vars, context) => {
      if (context?.previousLists) {
        for (const [key, data] of context.previousLists) {
          queryClient.setQueryData(key, data);
        }
      }
      if (context?.previousCount) {
        queryClient.setQueryData(NOTIFICATIONS_COUNT_KEY, context.previousCount);
      }
      queryClient.invalidateQueries({ queryKey: NOTIFICATIONS_LIST_KEY });
      if (!axios.isAxiosError(err) || err.response?.status !== 401) {
        toast.error('Não foi possível marcar como lida. Tente novamente.');
      }
    },
    onSettled: () => {
      queryClient.invalidateQueries({ queryKey: NOTIFICATIONS_COUNT_KEY });
    },
  });
}
