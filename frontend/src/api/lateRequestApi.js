import axiosClient from './axiosClient';

const PATH = '/timesheets/late-requests';

export const lateRequestApi = {
  getMyRequests: () => axiosClient.get(PATH),
  createRequest: (payload) => axiosClient.post(PATH, payload),
};
