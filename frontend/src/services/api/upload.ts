import axios from 'axios';
import { api } from '../api';

export interface UploadImageResult {
  key: string;
  url: string;
}

export async function uploadImage(file: File, campaignId?: string): Promise<UploadImageResult> {
  const formData = new FormData();
  formData.append('file', file);
  if (campaignId && campaignId.trim()) {
    formData.append('campaignId', campaignId.trim());
  }

  const response = await api.post<UploadImageResult>('/uploads/images', formData, {
    headers: {
      'Content-Type': 'multipart/form-data',
    },
  });

  return response.data;
}

export async function deleteImage(key: string): Promise<void> {
  await api.delete(`/uploads/images/${encodeURIComponent(key)}`);
}

/** Só uma resposta 4xx/5xx prova que o servidor recusou; timeout/queda de rede deixam o resultado ambíguo. */
export function isDefinitiveReject(error: unknown): boolean {
  return axios.isAxiosError(error) && !!error.response;
}

// Espelha MediaAssetService.STORAGE_KEY_PATTERN: só URLs geradas pelo nosso upload viram key.
const STORAGE_KEY_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(png|jpg)$/;

/** Extrai a key do último segmento do path da URL pública; devolve null para links externos ou data URLs. */
export function keyFromUrl(url: string | null | undefined): string | null {
  if (!url || url.startsWith('data:')) return null;
  const path = url.split(/[?#]/)[0];
  const segment = path.substring(path.lastIndexOf('/') + 1);
  return STORAGE_KEY_PATTERN.test(segment) ? segment : null;
}

/** Devolve a cota de uma imagem sem bloquear a UI; falhas são ignoradas (o servidor ainda reconcilia). */
export function releaseImage(key: string | null | undefined): void {
  if (key) {
    deleteImage(key).catch(() => undefined);
  }
}
