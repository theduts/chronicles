import { toast } from 'sonner';
import axios from 'axios';

export interface ProblemDetailBody {
  type?: string;
  title?: string;
  status?: number;
  detail?: string;
  errors?: Record<string, string>;
  retryAfterSeconds?: number;
}

// Um intervalo por id de toast: o toast do login e o do /join não cancelam um ao outro.
const rateLimitIntervals = new Map<string, ReturnType<typeof setInterval>>();

const DEFAULT_RATE_LIMIT_TOAST_ID = 'rate-limit-toast';

function defaultRateLimitMessage(countdown: string): string {
  return `Muitas tentativas de login. Tente novamente em ${countdown}.`;
}

function formatCountdown(totalSeconds: number): string {
  const clampedSeconds = Math.min(Math.max(0, totalSeconds), 3599);
  const minutes = Math.floor(clampedSeconds / 60);
  const seconds = clampedSeconds % 60;
  const mm = String(minutes).padStart(2, '0');
  const ss = String(seconds).padStart(2, '0');
  return `${mm}:${ss}`;
}

export function showApiErrorToast(error: unknown): void {
  let message = 'Ocorreu um erro inesperado.';

  if (axios.isAxiosError(error) && error.response?.data) {
    const data = error.response.data as ProblemDetailBody;
    if (typeof data.detail === 'string' && data.detail.trim().length > 0) {
      message = data.detail.trim();
    }
  }

  toast.error(message);
}

export function getRetryAfterSeconds(error: unknown): number {
  if (!axios.isAxiosError(error)) {
    return 60;
  }
  // axios deixa os nomes dos headers em minúsculas
  const headerVal = error.response?.headers?.['retry-after'];
  const parsedHeader = headerVal ? parseInt(String(headerVal), 10) : NaN;
  const bodySeconds = Number((error.response?.data as ProblemDetailBody | undefined)?.retryAfterSeconds);
  if (!isNaN(parsedHeader) && parsedHeader > 0) {
    return parsedHeader;
  }
  if (!isNaN(bodySeconds) && bodySeconds > 0) {
    return bodySeconds;
  }
  return 60;
}

export interface RateLimitToastOptions {
  id?: string;
  message?: (countdown: string) => string;
}

export function showRateLimitToast(retryAfterSeconds: number, options?: RateLimitToastOptions): void {
  const toastId = options?.id ?? DEFAULT_RATE_LIMIT_TOAST_ID;
  const buildMessage = options?.message ?? defaultRateLimitMessage;

  const stopInterval = () => {
    const running = rateLimitIntervals.get(toastId);
    if (running) {
      clearInterval(running);
      rateLimitIntervals.delete(toastId);
    }
  };

  // Mesma id: reinicia a contagem daquele toast sem duplicá-lo
  stopInterval();

  let remaining = Math.max(1, retryAfterSeconds);

  toast.info(buildMessage(formatCountdown(remaining)), {
    id: toastId,
    duration: (remaining + 2) * 1000,
    onDismiss: stopInterval,
    onAutoClose: stopInterval,
  });

  const interval = setInterval(() => {
    remaining -= 1;
    if (remaining <= 0) {
      stopInterval();
      toast.info('Você já pode tentar novamente.', {
        id: toastId,
        duration: 3000
      });
    } else {
      toast.info(buildMessage(formatCountdown(remaining)), {
        id: toastId,
        duration: (remaining + 2) * 1000
      });
    }
  }, 1000);
  rateLimitIntervals.set(toastId, interval);
}

export function extractFieldErrors(error: unknown): Record<string, string> | null {
  if (axios.isAxiosError(error) && error.response?.status === 400 && error.response.data) {
    const data = error.response.data as ProblemDetailBody;
    if (data.errors && typeof data.errors === 'object' && Object.keys(data.errors).length > 0) {
      return data.errors;
    }
  }
  return null;
}

