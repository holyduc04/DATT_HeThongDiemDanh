import axiosClient from './axiosClient';

export const attendanceApi = {
  checkIn: (payload) => axiosClient.post('/attendance/face-check-in', payload),
  checkOut: (payload) => axiosClient.post('/attendance/face-check-out', payload),
  remoteCheckIn: (payload) => axiosClient.post('/attendance/remote-check-in', payload),
  checkStatus: () => axiosClient.get('/attendance/check-status'),
  manualCheckout: (id) => axiosClient.post(`/attendance/manual-checkout/${id}`),
  getPendingRemote: () => axiosClient.get('/attendance/pending-remote'),
  approveRemote: (id, action) => axiosClient.post(`/attendance/approve-remote/${id}`, null, { params: { action } }),
};
