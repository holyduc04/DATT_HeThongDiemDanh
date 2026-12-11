const MAX_RAW_FILE_BYTES = 15 * 1024 * 1024;
const ALLOWED_URL_PREFIXES = ['data:image/', 'http://', 'https://', 'blob:', '/uploads/'];

export const normalizeCroppedFaceUrl = (raw) => {
  if (!raw || typeof raw !== 'string') return null;
  const trimmed = raw.trim();
  if (!trimmed) return null;
  if (ALLOWED_URL_PREFIXES.some((prefix) => trimmed.startsWith(prefix))) {
    return trimmed;
  }
  return `data:image/jpeg;base64,${trimmed}`;
};

const loadImageElement = (url) =>
  new Promise((resolve, reject) => {
    const img = new Image();
    img.onload = () => resolve(img);
    img.onerror = () =>
      reject(new Error('Định dạng ảnh không được trình duyệt hỗ trợ (ví dụ HEIC). Vui lòng chọn ảnh JPG hoặc PNG.'));
    img.src = url;
  });

export const prepareFaceUploadImage = async (file, { maxDimension = 1280, quality = 0.9 } = {}) => {
  if (!file) {
    throw new Error('Vui lòng chọn tệp ảnh hợp lệ.');
  }
  if (file.size > MAX_RAW_FILE_BYTES) {
    throw new Error('Ảnh quá lớn (tối đa 15MB). Vui lòng chọn ảnh nhỏ hơn.');
  }

  const objectUrl = URL.createObjectURL(file);
  try {
    const img = await loadImageElement(objectUrl);
    const naturalWidth = img.naturalWidth || img.width || 0;
    const naturalHeight = img.naturalHeight || img.height || 0;
    if (!naturalWidth || !naturalHeight) {
      throw new Error('Không đọc được kích thước ảnh. Vui lòng chọn ảnh JPG hoặc PNG khác.');
    }

    const scale = Math.min(1, maxDimension / Math.max(naturalWidth, naturalHeight));
    const width = Math.max(1, Math.round(naturalWidth * scale));
    const height = Math.max(1, Math.round(naturalHeight * scale));

    const canvas = document.createElement('canvas');
    canvas.width = width;
    canvas.height = height;
    const ctx = canvas.getContext('2d');
    if (!ctx) {
      throw new Error('Trình duyệt không hỗ trợ xử lý ảnh.');
    }

    ctx.fillStyle = '#ffffff';
    ctx.fillRect(0, 0, width, height);
    ctx.drawImage(img, 0, 0, width, height);

    const dataUrl = canvas.toDataURL('image/jpeg', quality);
    const blob = await new Promise((resolve, reject) => {
      canvas.toBlob(
        (result) => (result ? resolve(result) : reject(new Error('Không thể chuẩn hóa ảnh để tải lên.'))),
        'image/jpeg',
        quality
      );
    });

    const normalizedFile = new File([blob], 'face_upload.jpg', { type: 'image/jpeg' });
    return { file: normalizedFile, dataUrl };
  } finally {
    URL.revokeObjectURL(objectUrl);
  }
};
