import { api } from '../api';
import { buildImportFromUrlBody } from '../../utils/imageField';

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

export async function importImageFromUrl(url: string, campaignId?: string): Promise<UploadImageResult> {
  const response = await api.post<UploadImageResult>(
    '/uploads/images/from-url',
    buildImportFromUrlBody(url, campaignId),
  );
  return response.data;
}

export async function deleteImage(key: string): Promise<void> {
  await api.delete(`/uploads/images/${encodeURIComponent(key)}`);
}

export { isDefinitiveReject } from './uploadErrors';
