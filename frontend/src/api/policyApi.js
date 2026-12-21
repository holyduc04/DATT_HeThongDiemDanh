import axiosClient from './axiosClient';

export const policyApi = {
  list: () => axiosClient.get('/policies'),
  create: (payload) => axiosClient.post('/policies', payload),
  update: (id, payload) => axiosClient.put(`/policies/${id}`, payload),
  deactivate: (id) => axiosClient.delete(`/policies/${id}`),
  getPermissionOptions: () => axiosClient.get('/policies/permissions'),
  getDepartmentOptions: () => axiosClient.get('/policies/departments'),
  uploadDocument: (file) => {
    const formData = new FormData();
    formData.append('file', file);
    return axiosClient.post('/policies/upload-document', formData, {
      headers: { 'Content-Type': 'multipart/form-data' },
    });
  },
  extractParameters: (input) =>
    axiosClient.post(
      '/policies/extract-parameters',
      typeof input === 'string' ? { text: input } : input
    ),
  previewScheduleSync: (payload) => axiosClient.post('/policies/preview-schedule-sync', payload),
  getLiveParameters: () => axiosClient.get('/policies/live-parameters'),
};
