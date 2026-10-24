import axiosClient from './axiosClient';

export const disbursementApi = {
  getByRevision: (revisionId) => axiosClient.get(`/disbursements/orders/by-revision/${revisionId}`),
  create: (payrollRevisionId) => axiosClient.post('/disbursements/orders', { payrollRevisionId }),
  retry: (orderId, reason) => axiosClient.post(`/disbursements/orders/${orderId}/retry`, { reason }),
  sign: (orderId) => axiosClient.post(`/disbursements/orders/${orderId}/sign`),
  exportUnc: (orderId) => axiosClient.post(`/disbursements/orders/${orderId}/export-unc`),
  reconcile: (orderId, payload) => axiosClient.post(`/disbursements/orders/${orderId}/reconcile`, payload),
  getItems: (orderId) => axiosClient.get(`/disbursements/orders/${orderId}/items`),
};
