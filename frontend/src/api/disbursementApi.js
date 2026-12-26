import axiosClient from './axiosClient';

export const disbursementApi = {
  getSigningKeyStatus: () => axiosClient.get('/digital-signature/public-key'),
  initializeSigningKey: () => axiosClient.post('/digital-signature/generate-keys'),
  getByRevision: (revisionId) => axiosClient.get(`/disbursements/orders/by-revision/${revisionId}`),
  create: (payrollRevisionId) => axiosClient.post('/disbursements/orders', { payrollRevisionId }),
  retry: (orderId, reason) => axiosClient.post(`/disbursements/orders/${orderId}/retry`, { reason }),
  sign: (orderId) => axiosClient.post(`/disbursements/orders/${orderId}/sign`),
  exportUnc: (orderId) => axiosClient.post(`/disbursements/orders/${orderId}/export-unc`),
  dispatchToBank: (orderId) => axiosClient.post(`/disbursements/orders/${orderId}/dispatch-bank`),
  receiveSignedBankResult: (orderId, payload, signature) =>
    axiosClient.post(`/disbursements/orders/${orderId}/bank-result`, { payload, signature }),
  submitBankResultBatch: (orderId, fileName, items) =>
    axiosClient.post(`/disbursements/orders/${orderId}/bank-result/batch`, { fileName, items }),
  getReconciliationJobs: (orderId) => axiosClient.get(`/disbursements/orders/${orderId}/reconciliation-jobs`),
  getItems: (orderId) => axiosClient.get(`/disbursements/orders/${orderId}/items`),
};
