import axiosClient from './axiosClient';

export const disbursementApi = {
  initializeSigningKey: () => axiosClient.post('/digital-signature/generate-keys'),
  getByRevision: (revisionId) => axiosClient.get(`/disbursements/orders/by-revision/${revisionId}`),
  create: (payrollRevisionId) => axiosClient.post('/disbursements/orders', { payrollRevisionId }),
  retry: (orderId, reason) => axiosClient.post(`/disbursements/orders/${orderId}/retry`, { reason }),
  sign: (orderId) => axiosClient.post(`/disbursements/orders/${orderId}/sign`),
  exportUnc: (orderId) => axiosClient.post(`/disbursements/orders/${orderId}/export-unc`),
  receiveSignedBankResult: (orderId, payload, signature) =>
    axiosClient.post(`/disbursements/orders/${orderId}/bank-result`, { payload, signature }),
  getItems: (orderId) => axiosClient.get(`/disbursements/orders/${orderId}/items`),
};
