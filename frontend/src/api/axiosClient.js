import axios from 'axios';
import { getErrorMessage } from '../utils/errorMessage';
import { UI_MESSAGES } from '../utils/uiMessages';

const axiosClient = axios.create({
  baseURL: '/api/v1',
  headers: {
    'Content-Type': 'application/json',
  },
});

axiosClient.interceptors.request.use(
  (config) => {
    const token = localStorage.getItem('jwt_token');
    if (token) {
      config.headers.Authorization = `Bearer ${token}`;
    }
    if (typeof FormData !== 'undefined' && config.data instanceof FormData) {
      if (typeof config.headers?.setContentType === 'function') {
        config.headers.setContentType(undefined);
      } else if (config.headers) {
        delete config.headers['Content-Type'];
      }
    }
    return config;
  },
  (error) => Promise.reject(error)
);

axiosClient.interceptors.response.use(
  (response) => {
    // Return blob/binary as is
    if (response.config.responseType === 'blob' || response.data instanceof Blob) {
      return response.data;
    }

    const payload = response.data;
    // Unwrap ApiResponse: { success, code, message, data }
    if (payload && typeof payload === 'object' && 'success' in payload) {
      if (!payload.success) {
        const error = new Error(payload.message || 'Yêu cầu không thành công');
        error.code = payload.code;
        error.response = response;
        return Promise.reject(error);
      }
      // If data is provided (object, array, primitive), return unwrapped data
      if (payload.data !== undefined && payload.data !== null) {
        return payload.data;
      }
      // If data is null/void (e.g. ApiResponse<Void>), return payload so callers can check payload.message
      return payload;
    }

    return payload;
  },
  async (error) => {
    if (error.response) {
      if (typeof Blob !== 'undefined' && error.response.data instanceof Blob) {
        try {
          const text = await error.response.data.text();
          try {
            error.response.data = JSON.parse(text);
          } catch {
            error.response.data = text;
          }
        } catch {
          // ignore blob decode failure
        }
      }
      const { status, data } = error.response;
      if (status === 401) {
        localStorage.removeItem('jwt_token');
        localStorage.removeItem('user_role');
        localStorage.removeItem('user_name');
        localStorage.removeItem('user_id');
        if (window.location.pathname !== '/login') {
          window.location.href = '/login';
        }
      } else if (status === 403 && (data?.message?.includes('đổi mật khẩu') || data?.code === 'AUTH_006')) {
        if (window.location.pathname !== '/change-password') {
          window.location.href = '/change-password';
        }
      }
    }
    return Promise.reject(error);
  }
);

export { getErrorMessage, UI_MESSAGES };

export default axiosClient;

