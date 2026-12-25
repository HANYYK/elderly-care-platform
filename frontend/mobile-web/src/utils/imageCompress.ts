const DEFAULT_MAX_DIMENSION = 1600;
const DEFAULT_MAX_BYTES = 4.5 * 1024 * 1024;
const ALLOWED_FALLBACK_MIMES = new Set(['image/jpeg', 'image/png', 'image/webp']);
const ALLOWED_FALLBACK_EXTS = new Set(['jpg', 'jpeg', 'png', 'webp']);

interface DecodedSource {
  source: CanvasImageSource;
  width: number;
  height: number;
  cleanup: () => void;
}

function getFileExtension(name: string): string {
  const idx = name.lastIndexOf('.');
  return idx > 0 ? name.slice(idx + 1).toLowerCase() : '';
}

function buildNormalizedName(originalName: string, mimeType: string): string {
  const trimmed = (originalName || 'checkin-photo').trim();
  const base = trimmed.replace(/\.[^.]+$/, '') || 'checkin-photo';
  const safeBase = base.replace(/[^a-zA-Z0-9_-]/g, '_').slice(0, 48) || 'checkin-photo';
  const ext = mimeType === 'image/png' ? 'png' : mimeType === 'image/webp' ? 'webp' : 'jpg';
  return `${safeBase}.${ext}`;
}

async function decodeImage(file: File): Promise<DecodedSource> {
  if (typeof createImageBitmap === 'function') {
    try {
      const bitmap = await createImageBitmap(file);
      return {
        source: bitmap,
        width: bitmap.width,
        height: bitmap.height,
        cleanup: () => bitmap.close(),
      };
    } catch {
      // 部分旧内核或特殊图片回退至 Image 解码
    }
  }

  return new Promise<DecodedSource>((resolve, reject) => {
    const url = URL.createObjectURL(file);
    const img = new Image();
    img.onload = () => {
      resolve({
        source: img,
        width: img.naturalWidth || img.width,
        height: img.naturalHeight || img.height,
        cleanup: () => URL.revokeObjectURL(url),
      });
    };
    img.onerror = () => {
      URL.revokeObjectURL(url);
      reject(new Error('IMAGE_DECODE_FAILED'));
    };
    img.src = url;
  });
}

function canvasToJpegBlob(canvas: HTMLCanvasElement, quality: number): Promise<Blob> {
  return new Promise<Blob>((resolve, reject) => {
    canvas.toBlob(
      (blob) => {
        if (blob) {
          resolve(blob);
        } else {
          reject(new Error('CANVAS_EXPORT_FAILED'));
        }
      },
      'image/jpeg',
      quality,
    );
  });
}

function canFallbackToOriginal(file: File): boolean {
  if (file.size <= 0 || file.size > 5 * 1024 * 1024) return false;
  const ext = getFileExtension(file.name);
  return ALLOWED_FALLBACK_EXTS.has(ext) && (!file.type || ALLOWED_FALLBACK_MIMES.has(file.type.toLowerCase()));
}

/**
 * 护理员签到照片客户端归一化压缩：
 * - 自动兼容 iPhone HEIC/高像素原图（12MP-48MP）及 Android 超大原图
 * - 等比缩放至最长边 <= 1600px 并输出标准 JPEG（.jpg），稳定满足服务端 5MB 与 4096px 校验
 */
export async function compressCheckInPhoto(
  file: File,
  options?: { maxDimension?: number; maxBytes?: number },
): Promise<File> {
  const maxDimension = options?.maxDimension ?? DEFAULT_MAX_DIMENSION;
  const maxBytes = options?.maxBytes ?? DEFAULT_MAX_BYTES;

  let decoded: DecodedSource;
  try {
    decoded = await decodeImage(file);
  } catch {
    if (canFallbackToOriginal(file)) {
      return file;
    }
    throw new Error('当前照片格式暂不支持自动转换，请在手机相机设置中切换为“兼容性最佳”或重新拍照');
  }

  const canvas = document.createElement('canvas');
  try {
    const { source, width, height } = decoded;
    if (width <= 0 || height <= 0) {
      throw new Error('无法读取照片尺寸，请重新拍摄');
    }

    const scale = Math.min(1, maxDimension / Math.max(width, height));
    let targetW = Math.max(1, Math.round(width * scale));
    let targetH = Math.max(1, Math.round(height * scale));

    const ctx = canvas.getContext('2d');
    if (!ctx) {
      if (canFallbackToOriginal(file)) return file;
      throw new Error('浏览器暂不支持图片压缩，请更换较小照片重试');
    }

    const renderAndExport = async (w: number, h: number, quality: number): Promise<Blob> => {
      canvas.width = w;
      canvas.height = h;
      ctx.fillStyle = '#ffffff';
      ctx.fillRect(0, 0, w, h);
      ctx.drawImage(source, 0, 0, w, h);
      return canvasToJpegBlob(canvas, quality);
    };

    let blob = await renderAndExport(targetW, targetH, 0.82);
    if (blob.size > maxBytes) {
      blob = await renderAndExport(targetW, targetH, 0.68);
    }
    if (blob.size > maxBytes) {
      targetW = Math.max(1, Math.round(targetW * 0.75));
      targetH = Math.max(1, Math.round(targetH * 0.75));
      blob = await renderAndExport(targetW, targetH, 0.6);
    }
    if (blob.size > 5 * 1024 * 1024) {
      throw new Error('照片压缩后仍超过 5MB，请重新拍摄较小照片');
    }

    const outputMime =
      blob.type && ALLOWED_FALLBACK_MIMES.has(blob.type.toLowerCase())
        ? blob.type.toLowerCase()
        : 'image/jpeg';

    return new File([blob], buildNormalizedName(file.name, outputMime), {
      type: outputMime,
      lastModified: Date.now(),
    });
  } finally {
    decoded.cleanup();
    // 主动释放 iOS Safari Canvas 显存
    canvas.width = 0;
    canvas.height = 0;
  }
}
