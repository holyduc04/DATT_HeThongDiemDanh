import snapshot from './banks.json';

const CACHE_KEY = 'vietqr_bank_directory_v2';
const API_URL = 'https://api.vietqr.io/v2/banks';

const isBank = (bank) => bank && typeof bank.name === 'string'
  && /^\d{6,8}$/.test(String(bank.bin));

const normalize = (items) => items.filter(isBank).map((bank) => ({
  name: bank.name.trim(),
  shortName: typeof bank.shortName === 'string' ? bank.shortName.trim() : '',
  bin: String(bank.bin),
}));

export const findBank = (banks, bin, name) => banks.find((bank) => bank.bin === bin)
  || banks.find((bank) => [bank.name, bank.shortName].some((candidate) => candidate && candidate.toLocaleLowerCase('vi-VN') === name?.toLocaleLowerCase('vi-VN')));

export const loadBankDirectory = async () => {
  let cached;
  try {
    cached = JSON.parse(localStorage.getItem(CACHE_KEY) || 'null');
    if (cached?.date === new Date().toISOString().slice(0, 10) && Array.isArray(cached.banks) && cached.banks.length) {
      return normalize(cached.banks);
    }
  } catch {
    cached = null;
  }

  try {
    const response = await fetch(API_URL, { signal: AbortSignal.timeout(5000) });
    if (!response.ok) throw new Error('Không tải được danh mục ngân hàng');
    const payload = await response.json();
    const banks = normalize(Array.isArray(payload.data) ? payload.data : []);
    if (payload.code !== '00' || banks.length === 0) throw new Error('Danh mục ngân hàng không hợp lệ');
    try {
      localStorage.setItem(CACHE_KEY, JSON.stringify({ date: new Date().toISOString().slice(0, 10), banks }));
    } catch {
      // Bộ nhớ trình duyệt có thể bị chặn; danh mục vẫn dùng được trong phiên này.
    }
    return banks;
  } catch {
    return Array.isArray(cached?.banks) && cached.banks.length
      ? normalize(cached.banks)
      : normalize(snapshot.banks);
  }
};
