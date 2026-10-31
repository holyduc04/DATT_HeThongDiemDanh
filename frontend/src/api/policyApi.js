import axiosClient from './axiosClient';

export const policyApi = {
  list: () => axiosClient.get('/policies'),
  create: (payload) => axiosClient.post('/policies', payload),
  update: (id, payload) => axiosClient.put(`/policies/${id}`, payload),
  deactivate: (id) => axiosClient.delete(`/policies/${id}`),
  getPermissionOptions: () => axiosClient.get('/policies/permissions'),
  getDepartmentOptions: () => axiosClient.get('/policies/departments'),
};
