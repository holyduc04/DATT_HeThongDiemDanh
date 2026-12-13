import axiosClient from './axiosClient';

export const leaveApi = {
  // Đơn nghỉ phép & OT
  submitLeave: (params, file) => {
    const formData = new FormData();
    if (file) formData.append('file', file);
    return axiosClient.post('/leaves/submit', formData, {
      params,
      headers: { 'Content-Type': 'multipart/form-data' },
    });
  },
  getMyLeaves: () => axiosClient.get('/leaves/my-requests'),
  getActiveLeaveTypes: () => axiosClient.get('/leave-types', { params: { activeOnly: true } }),
  getMyBalance: (year) => axiosClient.get('/leaves/my-balance', { params: { year } }),
  getEntitlementProfile: (userId) => axiosClient.get(`/leaves/annual-entitlement/profile/${userId}`),
  saveEntitlementProfile: (userId, payload) => axiosClient.put(`/leaves/annual-entitlement/profile/${userId}`, payload),
  getAnnualEntitlement: (userId, year) => axiosClient.get(`/leaves/annual-entitlement/${userId}/${year}`),
  certifyAnnualEntitlement: (userId, year, payload) => axiosClient.put(`/leaves/annual-entitlement/${userId}/${year}`, payload),
  getAnnualEntitlementOverview: (year) =>
    axiosClient.get('/leaves/annual-entitlement/overview', { params: year ? { year } : {} }),
  initializeAnnualEntitlementYear: (year) =>
    axiosClient.post('/leaves/annual-entitlement/initialize-year', null, { params: year ? { year } : {} }),
  manageAnnualEntitlement: (userId, year, payload) =>
    axiosClient.put(`/leaves/annual-entitlement/${userId}/${year}/manage`, payload),
  previewAnnualLeave: (startDate, endDate) =>
    axiosClient.get('/leaves/preview', { params: { startDate, endDate } }),
  getAllLeaves: () => axiosClient.get('/leaves/all'),
  getOvertimePolicies: () => axiosClient.get('/leaves/overtime-policies'),
  getAvailableOvertimeShifts: (date) =>
    axiosClient.get('/leaves/overtime-shifts', { params: { date } }),
  createOvertimePolicy: (payload) => axiosClient.post('/leaves/overtime-policies', payload),
  cancelOwnLeave: (id, reason) => axiosClient.put(`/leaves/${id}/cancel`, reason ? { reason } : {}),
  acceptUnpaidExcess: (id) => axiosClient.post(`/leaves/${id}/accept-unpaid-excess`),
  acceptUnpaidLeave: (id) => axiosClient.post(`/leaves/${id}/accept-unpaid-leave`),
  updatePayPolicy: (id, payload) => axiosClient.put(`/leaves/${id}/pay-policy`, payload),
  updateLeaveStatus: (id, status, rejectionReason) =>
    axiosClient.put(`/leaves/${id}/status`, {
      status,
      ...(rejectionReason ? { rejectionReason } : {}),
    }),

  // Đơn đổi ca (Hỗ trợ X-Idempotency-Key chống spam nộp đơn)
  submitShiftChange: (payload, idempotencyKey) =>
    axiosClient.post('/shift-requests/submit', payload, {
      headers: idempotencyKey ? { 'X-Idempotency-Key': idempotencyKey } : {},
    }),
  getMyShiftChanges: () => axiosClient.get('/shift-requests/my-requests'),
  getAvailablePeers: (date, shiftId) =>
    axiosClient.get('/shift-requests/peers', { params: { date, shiftId } }),
  acceptShiftSwap: (id) => axiosClient.post(`/shift-requests/${id}/peer-accept`),
  rejectShiftSwap: (id, reason) => axiosClient.post(`/shift-requests/${id}/peer-reject`, { reason }),
  getAllShiftChanges: () => axiosClient.get('/shift-requests/pending'),
  cancelShiftChange: (id, reason) =>
    axiosClient.put(`/shift-requests/${id}/cancel`, reason ? { reason } : {}),
  updateShiftChangeStatus: (id, status, rejectionReason = '') =>
    status === 'APPROVED'
      ? axiosClient.post(`/shift-requests/${id}/approve`)
      : axiosClient.post(`/shift-requests/${id}/reject`, { reason: rejectionReason }),

  // Đơn giải trình sai giờ
  submitCorrection: (payload, idempotencyKey) =>
    axiosClient.post('/corrections/submit', payload, {
      headers: idempotencyKey ? { 'X-Idempotency-Key': idempotencyKey } : {},
    }),
  getMyCorrections: () => axiosClient.get('/corrections/my-requests'),
  getAllCorrections: () => axiosClient.get('/corrections/pending'),
  cancelCorrection: (id, reason) =>
    axiosClient.put(`/corrections/${id}/cancel`, reason ? { reason } : {}),
  updateCorrectionStatus: (id, status, rejectionReason = '') =>
    status === 'APPROVED'
      ? axiosClient.post(`/corrections/${id}/approve`)
      : axiosClient.post(`/corrections/${id}/reject`, { reason: rejectionReason }),
};
