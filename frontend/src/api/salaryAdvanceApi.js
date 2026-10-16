import axiosClient from './axiosClient';

export const salaryAdvanceApi = {
  getAdvances: (month, year) =>
    axiosClient.get('/salary-advances', { params: { month, year } }),

  getMyAdvances: () =>
    axiosClient.get('/salary-advances/my'),

  createAdvance: (payload) =>
    axiosClient.post('/salary-advances', payload),

  approveAdvance: (id) =>
    axiosClient.post(`/salary-advances/${id}/approve`),

  rejectAdvance: (id) =>
    axiosClient.post(`/salary-advances/${id}/reject`),
};
