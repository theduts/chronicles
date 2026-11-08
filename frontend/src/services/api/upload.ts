import axios from 'axios';
import { api } from '../api';
import { mediaKeyFromUrl, publicBaseFromUpload } from './mediaKey';

export interface UploadImageResult {
  key: string;
  url: string;
}

let learnedPublicBaseUrl: string | null = null;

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

  // Aprende a base pública do storage para reconhecer, nesta sessão, quais URLs guardadas são nossas.
  learnedPublicBaseUrl = publicBaseFromUpload(response.data?.url, response.data?.key) ?? learnedPublicBaseUrl;

  return response.data;
}

export async function deleteImage(key: string): Promise<void> {
  await api.delete(`/uploads/images/${encodeURIComponent(key)}`);
}

/** Só uma resposta 4xx/5xx prova que o servidor recusou; timeout/queda de rede deixam o resultado ambíguo. */
export function isDefinitiveReject(error: unknown): boolean {
  return axios.isAxiosError(error) && !!error.response;
}

function configuredPublicBaseUrl(): string | null {
  return learnedPublicBaseUrl || (import.meta.env?.VITE_MEDIA_PUBLIC_BASE_URL as string | undefined) || null;
}

/**
 * Key de uma URL que aponta para o NOSSO storage (mesma base do MediaUrlBuilder, `MEDIA_PUBLIC_BASE_URL` no backend).
 * Links externos e a falta de base conhecida dão null: na dúvida o cliente não apaga nada (WR-03).
 */
export function keyFromUrl(url: string | null | undefined): string | null {
  return mediaKeyFromUrl(url, configuredPublicBaseUrl());
}

/** Devolve a cota de uma imagem sem bloquear a UI; falhas são ignoradas (o servidor ainda reconcilia). */
export function releaseImage(key: string | null | undefined): void {
  if (key) {
    deleteImage(key).catch(() => undefined);
  }
}
