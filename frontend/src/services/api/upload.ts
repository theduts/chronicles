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
