import axiosClient from './axiosClient';

export const lateRequestAdminApi = {
  list: () => axiosClient.get('/timesheets/late-requests'),
  authorize: (id) => axiosClient.post(`/timesheets/late-requests/${id}/authorize`),
  reject: (id, reason) => axiosClient.post(`/timesheets/late-requests/${id}/reject`, { reason }),
  openAdjustment: (periodId, preIntakeId, reason) => axiosClient.post(
    `/timesheets/periods/${periodId}/open-adjustment`,
    { preIntakeId, reason },
  ),
};
