import axiosClient from './axiosClient';

export const userApi = {
  getUsersPaged: (params = {}) => axiosClient.get('/admin/users', { params }),
  getAllUsers: () => axiosClient.get('/admin/users/all'),
  createUser: (userData) => axiosClient.post('/admin/users', userData),
  updateUser: (id, userData) => axiosClient.put(`/admin/users/${id}`, userData),
  updateUserFace: (id, avatarBase64) => axiosClient.post(`/admin/face/users/${id}`, { avatarBase64 }),
  deleteUser: (id) => axiosClient.delete(`/admin/users/${id}`),
  resetPassword: (id) => axiosClient.post(`/admin/users/${id}/reset-password`),
  extractFace: (formData) =>
    axiosClient.post('/admin/face/extract', formData, {
      headers: { 'Content-Type': 'multipart/form-data' },
    }),
  getAuditLogs: (params) => axiosClient.get('/admin/audit-logs', { params }),
  getDashboardSummary: () => axiosClient.get('/admin/dashboard/summary'),
};

export default userApi;
