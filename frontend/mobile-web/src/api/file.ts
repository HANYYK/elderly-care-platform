import type { FileUploadVO } from '@shared/index';
import { http } from './http';

const FILE_PREFIX = '/api/v1/files/';

/**
 * 上传服务凭证照片（服务端双白名单 + 5MB 上限 + UUID 命名）
 */
export function uploadPhotoApi(file: File) {
  const formData = new FormData();
  formData.append('file', file);
  return http.post<FileUploadVO>('/files/upload', formData);
}

/**
 * 从 checkInPhotoUrl 或纯 fileKey 中提取标准 fileKey
 */
export function extractFileKey(photoUrlOrKey?: string | null): string {
  if (!photoUrlOrKey) return '';
  const trimmed = photoUrlOrKey.trim();
  if (trimmed.startsWith(FILE_PREFIX)) {
    return trimmed.slice(FILE_PREFIX.length);
  }
  return trimmed;
}

/**
 * 通过携带 Bearer JWT 的接口安全拉取图片字节并转为本地 ObjectURL（供 van-image 渲染）
 */
export async function fetchAuthorizedFileBlobUrl(photoUrlOrKey: string): Promise<string> {
  const key = extractFileKey(photoUrlOrKey);
  if (!key) return '';
  const blob = await http.getBlob(`/files/${encodeURIComponent(key)}`);
  return URL.createObjectURL(blob);
}
