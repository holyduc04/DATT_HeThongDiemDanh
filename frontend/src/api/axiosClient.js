import axios from 'axios';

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
  (error) => {
    if (error.response) {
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

/**
 * Helper to safely extract error message from ApiResponse or Error object
 */
export const getErrorMessage = (error, fallback = 'Đã có lỗi xảy ra. Vui lòng thử lại!') => {
  if (!error) return fallback;
  if (typeof error === 'string') return error;
  if (error.response?.data?.message) return error.response.data.message;
  if (typeof error.response?.data === 'string') {
    const raw = error.response.data.trim();
    if (raw.startsWith('<') || raw.includes('<html') || raw.includes('<!DOCTYPE')) {
      return `Máy chủ đang bận hoặc phản hồi lỗi (${error.response.status}). Vui lòng thử lại sau!`;
    }
    return raw;
  }
  if (error.message && typeof error.message === 'string') {
    const match = error.message.match(/^Request failed with status code (\d+)/);
    const status = error.response?.status || (match ? Number(match[1]) : null);
    if (match || (status && status >= 400)) {
      if (status === 403) return 'Bạn không có quyền thực hiện thao tác này.';
      if (status === 404) return 'Không tìm thấy dữ liệu yêu cầu.';
      if (status === 401) return 'Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.';
      return fallback;
    }
    return error.message;
  }
  return fallback;
};

export default axiosClient;

