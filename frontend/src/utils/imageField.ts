export type RemoveActor = 'owner' | 'dm-moderation' | 'admin';
export type RemovalMode = 'immediate' | 'on-save';

export interface RemovalConfirmParams {
  removeActor: RemoveActor;
  variant?: 'portrait' | 'banner';
  removalMode?: RemovalMode;
  subjectName?: string;
  ownerName?: string;
}

export interface RemovalConfirmCopy {
  title: string;
  before: string;
  subject?: string;
  after: string;
  confirmText: string;
}

export interface RemovalToastParams {
  removeActor?: RemoveActor;
  variant?: 'portrait' | 'banner';
  removalMode?: RemovalMode;
  subjectName?: string;
}

/**
 * Retorna a chave do envio a ser descartada quando substituída ou cancelada.
 * Se candidateKey for igual a originalKey ou for nula, nada é descartado.
 */
export function uploadKeyToDiscard(
  originalKey: string | null | undefined,
  candidateKey: string | null | undefined,
): string | null {
  if (candidateKey && candidateKey !== originalKey) {
    return candidateKey;
  }
  return null;
}

/**
 * Monta o payload para importação de imagem a partir de link público.
 * Remove espaços e só anexa campaignId quando for string não vazia.
 */
export function buildImportFromUrlBody(
  url: string,
  campaignId?: string,
): { url: string; campaignId?: string } {
  const trimmedUrl = (url ?? '').trim();
  const trimmedCampaignId = (campaignId ?? '').trim();
  if (trimmedCampaignId.length > 0) {
    return { url: trimmedUrl, campaignId: trimmedCampaignId };
  }
  return { url: trimmedUrl };
}

/**
 * Extrai a mensagem de erro do servidor a partir do corpo retornado pela API.
 */
export function imageErrorMessage(body: unknown): string {
  if (body && typeof body === 'object') {
    const record = body as Record<string, unknown>;
    const errors = record.errors as Record<string, unknown> | undefined;
    if (errors && typeof errors === 'object') {
      const candidates = [
        errors.url,
        errors.portraitUrl,
        errors.imageUrl,
        errors.illustrationUrl,
        errors.ilustracao,
      ];
      for (const candidate of candidates) {
        if (typeof candidate === 'string' && candidate.trim().length > 0) {
          return candidate;
        }
      }
    }
    if (typeof record.detail === 'string' && record.detail.trim().length > 0) {
      return record.detail;
    }
  }
  return 'Não foi possível enviar a imagem. Tente novamente.';
}

/**
 * Monta os textos da confirmação de remoção de imagem de acordo com o ator e o modo.
 */
export function removalConfirmCopy(params: RemovalConfirmParams): RemovalConfirmCopy {
  const { removeActor, variant, removalMode = 'immediate', subjectName, ownerName } = params;

  if (removalMode === 'on-save') {
    return {
      title: 'Remover Imagem',
      before: '',
      after: 'A imagem será apagada quando você salvar e não poderá ser recuperada.',
      confirmText: 'Remover imagem',
    };
  }

  if (removeActor === 'owner' && variant === 'portrait') {
    return {
      title: 'Remover Retrato',
      before: 'O retrato de ',
      subject: subjectName ?? '',
      after: ' será apagado do servidor. Você pode enviar outro quando quiser. Esta ação não pode ser desfeita.',
      confirmText: 'Remover retrato',
    };
  }

  if (removeActor === 'dm-moderation') {
    const ownerSegment = ownerName && ownerName.trim().length > 0 ? `, de ${ownerName.trim()}` : '';
    return {
      title: 'Remover Imagem',
      before: 'A imagem de ',
      subject: subjectName ?? '',
      after: `${ownerSegment} será apagada da ficha. Use esta ação para tirar uma imagem indevida da mesa. O jogador pode enviar outra imagem e não recebe aviso da remoção. Esta ação não pode ser desfeita.`,
      confirmText: 'Remover imagem',
    };
  }

  return {
    title: 'Remover Imagem',
    before: '',
    after: 'Esta imagem será apagada do servidor e retirada de onde está em uso. Esta ação não pode ser desfeita.',
    confirmText: 'Remover imagem',
  };
}

/**
 * Retorna a mensagem de toast correspondente à remoção de imagem.
 */
export function removalToastMessage(params?: RemovalToastParams): string {
  if (params?.removalMode === 'on-save') {
    return 'Imagem marcada para remoção. Salve para confirmar.';
  }
  if (params?.removeActor === 'owner' && params?.variant === 'portrait') {
    return 'Retrato removido';
  }
  if ((params?.removeActor === 'dm-moderation' || params?.removeActor === 'admin') && params?.subjectName) {
    return `Imagem de ${params.subjectName} removida`;
  }
  return 'Imagem removida';
}
