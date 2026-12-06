import axiosClient from './axiosClient';

export const profileApi = {
  getOwnProfile: () => axiosClient.get('/profile'),
  updateOwnBankAccount: (details) => axiosClient.put('/profile/bank-account', details),
  updateOwnContact: (details) => axiosClient.put('/profile/contact', details),
};
