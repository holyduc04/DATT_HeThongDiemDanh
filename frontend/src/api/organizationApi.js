import axiosClient from './axiosClient';

export const organizationApi = {
  getCatalog: () => axiosClient.get('/organization/catalog'),
};
