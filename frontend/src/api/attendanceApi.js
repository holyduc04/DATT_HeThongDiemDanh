import axiosClient from './axiosClient';

export const attendanceApi = {
  checkIn: (payload, config = {}) => axiosClient.post('/attendance/face-check-in', payload, config),
  checkOut: (payload, config = {}) => axiosClient.post('/attendance/face-check-out', payload, config),
  getVerificationJob: (jobUuid) => axiosClient.get(`/attendance/verification-jobs/${jobUuid}`),
  getAdminVerificationJobs: (params = {}) => axiosClient.get('/admin/verification-jobs', { params }),
  retryVerificationJob: (jobUuid) => axiosClient.post(`/admin/verification-jobs/${jobUuid}/retry`),
  manualApproveVerificationJob: (jobUuid, reason) =>
    axiosClient.post(`/admin/verification-jobs/${jobUuid}/manual-approve`, { reason }),
  manualRejectVerificationJob: (jobUuid, reason) =>
    axiosClient.post(`/admin/verification-jobs/${jobUuid}/manual-reject`, { reason }),
  remoteCheckIn: (payload) => axiosClient.post('/attendance/remote-check-in', payload),
  remoteCheckOut: (payload) => axiosClient.post('/attendance/remote-check-out', payload || {}),
  cancelRemoteCheckIn: (id, reason) =>
    axiosClient.put(`/attendance/remote-check-in/${id}/cancel`, reason ? { reason } : {}),
  checkStatus: () => axiosClient.get('/attendance/check-status'),
  manualCheckout: (id, payload) => axiosClient.post(`/attendance/manual-checkout/${id}`, payload || {}),
  manualMarkAbsent: (payload) => axiosClient.post('/attendance/manual-mark-absent', payload),
  getPendingRemote: () => axiosClient.get('/attendance/pending-remote'),
  approveRemote: (id, action) => axiosClient.post(`/attendance/approve-remote/${id}`, null, { params: { action } }),
};
