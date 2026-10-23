import axiosClient from './axiosClient';

export const leaveApi = {
  // Đơn nghỉ phép & OT
  submitLeave: (formData) =>
    axiosClient.post('/leaves/submit', formData, {
      headers: { 'Content-Type': 'multipart/form-data' },
    }),
  getMyLeaves: () => axiosClient.get('/leaves/my-requests'),
  getAllLeaves: () => axiosClient.get('/leaves/all'),
  updateLeaveStatus: (id, status) => axiosClient.put(`/leaves/${id}/status`, { status }),

  // Đơn đổi ca (Hỗ trợ X-Idempotency-Key chống spam nộp đơn)
  submitShiftChange: (payload, idempotencyKey) =>
    axiosClient.post('/shift-requests/submit', payload, {
      headers: idempotencyKey ? { 'X-Idempotency-Key': idempotencyKey } : {},
    }),
  getMyShiftChanges: () => axiosClient.get('/shift-requests/my-requests'),
  acceptShiftSwap: (id) => axiosClient.post(`/shift-requests/${id}/peer-accept`),
  getAllShiftChanges: () => axiosClient.get('/shift-requests/pending'),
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
  updateCorrectionStatus: (id, status, rejectionReason = '') =>
    status === 'APPROVED'
      ? axiosClient.post(`/corrections/${id}/approve`)
      : axiosClient.post(`/corrections/${id}/reject`, { reason: rejectionReason }),
};
