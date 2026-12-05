import axios from 'axios';

export const ACCOUNT_DELETION_LOCAL_STORAGE_KEYS = [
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
  'daemon_mock_logins',
] as const;

export function normalizeConfirmationEmail(email: string | null | undefined): string {
  return String(email ?? '').trim().toLowerCase();
}

export function doesConfirmationEmailMatch(
  typedEmail: string | null | undefined,
  targetEmail: string | null | undefined
): boolean {
  const normalizedTarget = normalizeConfirmationEmail(targetEmail);
  if (normalizedTarget.length === 0) return false;
  return normalizeConfirmationEmail(typedEmail) === normalizedTarget;
}

export function formatExistenceDuration(
  createdAt: string | null | undefined,
  nowMs: number = Date.now()
): string {
  if (!createdAt) return 'Tempo indisponível';
  const created = new Date(createdAt);
  if (Number.isNaN(created.getTime())) return 'Tempo indisponível';

  const diffMs = Math.max(0, nowMs - created.getTime());
  const days = Math.floor(diffMs / (1000 * 60 * 60 * 24));

  if (days < 1) return 'Criada hoje';
  if (days === 1) return '1 dia de existência';
  if (days < 30) return `${days} dias de existência`;

  const months = Math.floor(days / 30);
  if (months < 12) {
    return months === 1 ? '1 mês de existência' : `${months} meses de existência`;
  }

  const years = Math.floor(days / 365);
  const remainingMonths = Math.floor((days % 365) / 30);
  const yearLabel = years === 1 ? '1 ano' : `${years} anos`;
  if (remainingMonths === 0) return `${yearLabel} de existência`;
  const monthLabel = remainingMonths === 1 ? '1 mês' : `${remainingMonths} meses`;
  return `${yearLabel} e ${monthLabel} de existência`;
}

export function extractDeleteErrorMessage(err: unknown): string {
  if (axios.isAxiosError(err)) {
    const status = err.response?.status;
    const data = err.response?.data as
      | { detail?: string; message?: string; retryAfterSeconds?: number }
      | undefined;

    if (status === 429) {
      const retryHeader = err.response?.headers?.['retry-after'];
      const seconds = data?.retryAfterSeconds ?? (retryHeader ? Number(retryHeader) : undefined);
      if (seconds && !Number.isNaN(seconds)) {
        return `Muitas tentativas incorretas. Aguarde ${seconds}s para tentar novamente.`;
      }
      return data?.detail || 'Muitas tentativas incorretas. Aguarde antes de tentar novamente.';
    }
    if (status === 403) {
      return data?.detail || 'Senha atual incorreta.';
    }
    if (status === 409) {
      return data?.detail || 'Não é possível remover esta conta no momento.';
    }
    if (status === 400) {
      return data?.detail || 'Verifique os dados informados e tente novamente.';
    }
    return data?.detail || data?.message || 'Não foi possível remover a conta. Tente novamente.';
  }
  return 'Não foi possível remover a conta. Tente novamente.';
}
