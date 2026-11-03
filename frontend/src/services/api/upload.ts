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
