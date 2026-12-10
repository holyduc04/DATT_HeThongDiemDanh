import { ERROR_CODE_MESSAGES, HTTP_STATUS_MESSAGES, NETWORK_MESSAGES } from './uiMessages.js';

const TECHNICAL_MSG_RE = /^(Request failed with status code \d+|Network Error|timeout of \d+ms exceeded)$/i;

export const getErrorMessage = (error, fallback = NETWORK_MESSAGES.generic) => {
  if (!error) return fallback;
  if (typeof error === 'string') {
    const trimmed = error.trim();
    if (!trimmed) return fallback;
    if (/^Network Error$/i.test(trimmed)) return NETWORK_MESSAGES.offline;
    if (/timeout/i.test(trimmed)) return NETWORK_MESSAGES.timeout;
    if (TECHNICAL_MSG_RE.test(trimmed)) return fallback;
    return trimmed;
  }

  const data = error.response?.data;
  const status = error.response?.status;
  const code = data?.code || error.code;

  if (data && typeof data === 'object' && !(typeof Blob !== 'undefined' && data instanceof Blob)) {
    const backendMsg = typeof data.message === 'string' ? data.message.trim() : '';
    const fieldErrors =
      data.errors && typeof data.errors === 'object' && !Array.isArray(data.errors)
        ? [...new Set(Object.values(data.errors).filter((v) => typeof v === 'string' && v.trim()).map((v) => v.trim()))]
        : [];

    if (backendMsg && fieldErrors.length > 0) {
      const joined = fieldErrors.slice(0, 3).join('; ');
      return backendMsg.includes(joined) ? backendMsg : `${backendMsg} (${joined})`;
    }
    if (backendMsg && !TECHNICAL_MSG_RE.test(backendMsg)) return backendMsg;
    if (fieldErrors.length > 0) return fieldErrors.slice(0, 3).join('; ');
    if (code && ERROR_CODE_MESSAGES[code]) return ERROR_CODE_MESSAGES[code];
  }

  if (typeof data === 'string') {
    const raw = data.trim();
    if (raw) {
      if (raw.startsWith('<') || raw.includes('<html') || raw.includes('<!DOCTYPE')) {
        return NETWORK_MESSAGES.serverBusy(status);
      }
      if (!TECHNICAL_MSG_RE.test(raw)) return raw;
    }
  }

  if (error.code === 'ECONNABORTED' || /timeout of \d+ms exceeded/i.test(error.message || '')) {
    return NETWORK_MESSAGES.timeout;
  }
  if (/^Network Error$/i.test(error.message || '') || (!error.response && error.request)) {
    return NETWORK_MESSAGES.offline;
  }

  const msg = typeof error.message === 'string' ? error.message.trim() : '';
  const statusMatch = msg.match(/^Request failed with status code (\d+)/);
  const resolvedStatus = status || (statusMatch ? Number(statusMatch[1]) : null);

  if (code && ERROR_CODE_MESSAGES[code]) {
    return ERROR_CODE_MESSAGES[code];
  }

  if (statusMatch || (resolvedStatus && resolvedStatus >= 400)) {
    if (HTTP_STATUS_MESSAGES[resolvedStatus]) return HTTP_STATUS_MESSAGES[resolvedStatus];
    if (resolvedStatus >= 500) return HTTP_STATUS_MESSAGES[500];
    return fallback;
  }

  if (msg && !TECHNICAL_MSG_RE.test(msg)) {
    return msg;
  }
  return fallback;
};
