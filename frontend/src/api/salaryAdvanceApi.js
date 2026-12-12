import axiosClient from './axiosClient';

export const salaryAdvanceApi = {
  getAdvances: (month, year) =>
    axiosClient.get('/salary-advances', { params: { month, year } }),

  getMyAdvances: () =>
    axiosClient.get('/salary-advances/my'),

  createAdvance: (payload) =>
    axiosClient.post('/salary-advances', payload),

  cancelAdvance: (id, reason) =>
    axiosClient.put(`/salary-advances/${id}/cancel`, reason ? { reason } : {}),

  approveAdvance: (id) =>
    axiosClient.post(`/salary-advances/${id}/approve`),

  rejectAdvance: (id, reason) =>
    axiosClient.post(`/salary-advances/${id}/reject`, { reason }),

  recordDisbursement: (id, reference, evidence) =>
    axiosClient.post(`/salary-advances/${id}/disburse`, { reference, evidence }),

  receiveSignedBankResult: (id, payload, signature) =>
    axiosClient.post(`/salary-advances/${id}/bank-result`, { payload, signature }),

  getCurrentPolicy: (month, year) =>
    axiosClient.get('/salary-advances/policies/current', { params: { month, year } }),

  getPolicies: () =>
    axiosClient.get('/salary-advances/policies'),

  createPolicy: (payload) =>
    axiosClient.post('/salary-advances/policies', payload),
};
