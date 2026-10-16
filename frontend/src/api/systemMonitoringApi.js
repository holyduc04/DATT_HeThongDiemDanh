import axiosClient from './axiosClient';

const systemMonitoringApi = {
  getHealth: () => {
    return axiosClient.get('/system/monitoring/health');
  },
  getMetrics: () => {
    return axiosClient.get('/system/monitoring/metrics');
  },
};

export default systemMonitoringApi;
