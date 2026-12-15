import axiosClient from './axiosClient';

export const systemConfigApi = {
  getAll: (group) =>
    axiosClient.get('/system-configs', group ? { params: { group } } : undefined),
  update: (key, configValue, reason = '') =>
    axiosClient.put(`/system-configs/${encodeURIComponent(key)}`, {
      configValue: String(configValue),
      reason,
    }),
};

export default systemConfigApi;
