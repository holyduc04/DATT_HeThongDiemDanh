import React, { useCallback, useEffect, useState } from 'react';
import { Building2, CreditCard, Pencil, RefreshCw, UserRound, X } from 'lucide-react';
import { Select } from 'antd';
import { profileApi } from '../../api/profileApi';
import { getErrorMessage } from '../../api/axiosClient';
import { useAuth } from '../../context/AuthContext';
import bankSnapshot from '../../data/banks.json';
import { findBank, loadBankDirectory } from '../../data/bankDirectory';
import { getAccountStatusLabel, getRoleLabel, getGenderLabel } from '../../utils/displayLabels';

const emptyBankForm = { bankAccountNumber: '', bankAccountName: '', bankBin: '' };
const display = (value) => value || 'Chưa cập nhật';
const searchText = (value) => String(value || '').normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase().replace(/đ/g, 'd');

const Detail = ({ label, value }) => <div className="min-w-0 border-b border-slate-100 py-3 last:border-0">
  <dt className="text-xs font-medium text-slate-500">{label}</dt>
  <dd className="mt-1 break-words text-sm font-semibold text-slate-800" title={value}>{display(value)}</dd>
</div>;

export const EmployeeProfile = () => {
  const { hasPermission } = useAuth();
  const canEditBank = hasPermission('user:update_bank_own');
  const canEditContact = hasPermission('user:update_contact_own');
  const [profile, setProfile] = useState(null);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [editing, setEditing] = useState(false);
  const [editingContact, setEditingContact] = useState(false);
  const [contactForm, setContactForm] = useState({ phoneNumber: '', personalEmail: '' });
  const [contactError, setContactError] = useState('');
  const [bankForm, setBankForm] = useState(emptyBankForm);
  const [banks, setBanks] = useState(bankSnapshot.banks);
  const [error, setError] = useState('');
  const [formError, setFormError] = useState('');
  const [success, setSuccess] = useState('');

  const loadProfile = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      setProfile(await profileApi.getOwnProfile());
    } catch (requestError) {
      setError(getErrorMessage(requestError, 'Không tải được thông tin cá nhân. Vui lòng thử lại.'));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { loadProfile(); }, [loadProfile]);
  useEffect(() => {
    let active = true;
    loadBankDirectory().then((items) => { if (active) setBanks(items); });
    return () => { active = false; };
  }, []);

  const startEditing = () => {
    const currentBank = findBank(banks, profile?.bankBin, profile?.bankName);
    setBankForm({
      bankAccountNumber: '',
      bankAccountName: profile?.bankAccountName || '',
      bankBin: currentBank?.bin || '',
    });
    setFormError('');
    setSuccess('');
    setEditing(true);
  };

  const updateField = (field, value) => setBankForm((current) => ({ ...current, [field]: value }));

  const saveContact = async (event) => {
    event.preventDefault();
    const payload = {
      phoneNumber: contactForm.phoneNumber.trim(),
      personalEmail: contactForm.personalEmail.trim(),
    };
    if (payload.phoneNumber && (payload.phoneNumber.length > 15 || !/^\+?[0-9]{9,15}$/.test(payload.phoneNumber))) {
      setContactError('Số điện thoại phải gồm 9 đến 15 ký tự và chỉ chứa chữ số, có thể bắt đầu bằng +.');
      return;
    }
    if (payload.personalEmail && (payload.personalEmail.length > 150 || !/^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}$/.test(payload.personalEmail))) {
      setContactError('Email cá nhân không hợp lệ hoặc dài quá 150 ký tự.');
      return;
    }
    setSaving(true);
    setContactError('');
    try {
      const contact = await profileApi.updateOwnContact(payload);
      setProfile((current) => ({ ...current, phoneNumber: contact.phoneNumber, personalEmail: contact.personalEmail }));
      setEditingContact(false);
      setSuccess('Đã cập nhật thông tin liên hệ.');
    } catch (requestError) {
      setContactError(getErrorMessage(requestError, 'Không lưu được thông tin liên hệ. Vui lòng thử lại.'));
    } finally {
      setSaving(false);
    }
  };

  const saveBank = async (event) => {
    event.preventDefault();
    const selectedBank = banks.find((bank) => bank.bin === bankForm.bankBin);
    if (!selectedBank) {
      setFormError('Vui lòng chọn ngân hàng trong danh sách.');
      return;
    }
    const payload = {
      bankAccountNumber: bankForm.bankAccountNumber.trim(),
      bankAccountName: bankForm.bankAccountName.trim(),
      bankName: selectedBank.name.length <= 100 ? selectedBank.name : selectedBank.shortName,
      bankBin: selectedBank.bin,
    };
    if (!/^[0-9]{6,30}$/.test(payload.bankAccountNumber)) {
      setFormError('Số tài khoản phải gồm 6 đến 30 chữ số.');
      return;
    }
    if (!payload.bankAccountName) {
      setFormError('Vui lòng nhập tên chủ tài khoản.');
      return;
    }
    setSaving(true);
    setFormError('');
    try {
      setProfile(await profileApi.updateOwnBankAccount(payload));
      setBankForm(emptyBankForm);
      setEditing(false);
      setSuccess('Đã cập nhật tài khoản ngân hàng.');
    } catch (requestError) {
      setFormError(getErrorMessage(requestError, 'Không lưu được tài khoản ngân hàng. Vui lòng thử lại.'));
    } finally {
      setSaving(false);
    }
  };

  return <section className="space-y-5">
    <div className="flex flex-wrap items-start justify-between gap-3">
      <div>
        <div className="flex items-center gap-2 text-indigo-700"><UserRound size={22} /><h1 className="text-xl font-bold text-slate-900">Thông tin cá nhân</h1></div>
        <p className="mt-1 text-sm text-slate-500">Xem hồ sơ, thông tin liên hệ và thông tin nhận lương của bạn.</p>
      </div>
      <button type="button" onClick={loadProfile} disabled={loading || saving} className="inline-flex items-center gap-2 rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm text-slate-700 hover:bg-slate-50 disabled:opacity-50"><RefreshCw size={16} /> Làm mới</button>
    </div>

    {error && <div role="alert" className="rounded-lg border border-red-200 bg-red-50 p-3 text-sm text-red-700">{error}</div>}
    {success && <div role="status" className="rounded-lg border border-emerald-200 bg-emerald-50 p-3 text-sm text-emerald-800">{success}</div>}
    {loading && !profile ? <div className="rounded-2xl border border-slate-200 bg-white p-8 text-center text-sm text-slate-500">Đang tải thông tin cá nhân...</div> : profile && <div className="grid gap-5 lg:grid-cols-2">
      <article className="rounded-2xl border border-slate-200 bg-white shadow-sm">
        <div className="flex flex-wrap items-center justify-between gap-3 border-b border-slate-100 px-5 py-4">
          <div className="flex items-center gap-2 text-indigo-700"><UserRound size={19} /><h2 className="font-semibold text-slate-900">Hồ sơ nhân viên</h2></div>
          {canEditContact && !editingContact && <button type="button" onClick={() => {
            setContactForm({ phoneNumber: profile.phoneNumber || '', personalEmail: profile.personalEmail || '' });
            setContactError(''); setSuccess(''); setEditingContact(true);
          }} className="inline-flex items-center gap-2 rounded-lg border border-indigo-200 px-3 py-2 text-sm font-medium text-indigo-700 hover:bg-indigo-50"><Pencil size={15} /> Cập nhật liên hệ</button>}
        </div>
        <dl className="grid gap-x-5 px-5 py-2 sm:grid-cols-2">
          <Detail label="Họ và tên" value={profile.fullName} />
          <Detail label="Email công vụ" value={profile.email} />
          <Detail label="Email cá nhân" value={profile.personalEmail} />
          <Detail label="Số điện thoại" value={profile.phoneNumber} />
          <Detail label="Số CCCD" value={profile.citizenId} />
          <Detail label="Ngày sinh" value={profile.dateOfBirth} />
          <Detail label="Giới tính" value={getGenderLabel(profile.gender)} />
          <Detail label="Chức danh" value={profile.jobTitle} />
          <Detail label="Vai trò" value={profile.roleName || getRoleLabel(profile.role)} />
          <Detail label="Chi nhánh" value={profile.branchName} />
          <Detail label="Phòng ban" value={profile.department} />
          <Detail label="Ca làm việc" value={profile.shiftName} />
          <Detail label="Trạng thái tài khoản" value={getAccountStatusLabel(profile.status)} />
        </dl>
        {editingContact && <form onSubmit={saveContact} className="space-y-4 border-t border-slate-100 p-5">
          <p className="text-xs text-slate-500">Để trống trường cần xóa. Email công vụ và các thông tin nhân sự do bộ phận phụ trách quản lý.</p>
          <label className="block text-sm font-medium text-slate-700">Số điện thoại
            <input type="tel" autoComplete="tel" maxLength={15} value={contactForm.phoneNumber} onChange={(event) => setContactForm((current) => ({ ...current, phoneNumber: event.target.value }))} className="mt-1 block w-full rounded-lg border border-slate-300 px-3 py-2 text-slate-900 outline-none focus:border-indigo-500 focus:ring-2 focus:ring-indigo-100" />
          </label>
          <label className="block text-sm font-medium text-slate-700">Email cá nhân
            <input type="email" autoComplete="email" maxLength={150} value={contactForm.personalEmail} onChange={(event) => setContactForm((current) => ({ ...current, personalEmail: event.target.value }))} className="mt-1 block w-full rounded-lg border border-slate-300 px-3 py-2 text-slate-900 outline-none focus:border-indigo-500 focus:ring-2 focus:ring-indigo-100" />
          </label>
          {contactError && <p role="alert" className="text-sm text-red-700">{contactError}</p>}
          <div className="flex flex-wrap gap-2">
            <button type="submit" disabled={saving} className="rounded-lg bg-indigo-600 px-4 py-2 text-sm font-semibold text-white hover:bg-indigo-700 disabled:opacity-50">{saving ? 'Đang lưu...' : 'Lưu liên hệ'}</button>
            <button type="button" disabled={saving} onClick={() => { setEditingContact(false); setContactError(''); }} className="inline-flex items-center gap-1 rounded-lg border border-slate-200 px-4 py-2 text-sm text-slate-700 hover:bg-slate-50 disabled:opacity-50"><X size={15} /> Hủy</button>
          </div>
        </form>}
        <p className="border-t border-slate-100 px-5 py-3 text-xs text-slate-500">Thông tin nhân sự do bộ phận phụ trách quản lý.</p>
      </article>

      <article className="self-start rounded-2xl border border-slate-200 bg-white shadow-sm">
        <div className="flex flex-wrap items-center justify-between gap-3 border-b border-slate-100 px-5 py-4">
          <div className="flex items-center gap-2 text-indigo-700"><CreditCard size={19} /><h2 className="font-semibold text-slate-900">Tài khoản ngân hàng</h2></div>
          {canEditBank && !editing && <button type="button" onClick={startEditing} className="inline-flex items-center gap-2 rounded-lg border border-indigo-200 px-3 py-2 text-sm font-medium text-indigo-700 hover:bg-indigo-50"><Pencil size={15} /> Cập nhật</button>}
        </div>
        {!editing ? <dl className="px-5 py-2">
          <Detail label="Ngân hàng" value={findBank(banks, profile.bankBin, profile.bankName)?.name || profile.bankName} />
          <Detail label="Chủ tài khoản" value={profile.bankAccountName} />
          <Detail label="Số tài khoản" value={profile.bankAccountNumber} />
        </dl> : <form onSubmit={saveBank} className="space-y-4 p-5">
          <p className="text-xs text-slate-500">Nhập lại đầy đủ số tài khoản khi cập nhật. Số hiện tại được che để bảo vệ thông tin.</p>
          <div className="text-sm font-medium text-slate-700">
            <label htmlFor="profile-bank-select">Ngân hàng</label>
            <Select
              id="profile-bank-select"
              showSearch
              size="large"
              className="mt-1 w-full"
              placeholder="Chọn ngân hàng"
              value={bankForm.bankBin || undefined}
              onChange={(value) => updateField('bankBin', value)}
              filterOption={(query, option) => searchText(option?.searchName).includes(searchText(query))}
              title={banks.find((bank) => bank.bin === bankForm.bankBin)?.name}
              optionRender={(option) => <span title={option.data.label} className="block whitespace-normal leading-5">{option.data.label}</span>}
              options={banks.map((bank) => ({ value: bank.bin, label: bank.name, searchName: `${bank.name} ${bank.shortName}` }))}
            />
          </div>
          <label className="block text-sm font-medium text-slate-700">Tên chủ tài khoản
            <input autoComplete="name" maxLength={150} required value={bankForm.bankAccountName} onChange={(event) => updateField('bankAccountName', event.target.value)} className="mt-1 block w-full rounded-lg border border-slate-300 px-3 py-2 text-slate-900 outline-none focus:border-indigo-500 focus:ring-2 focus:ring-indigo-100" />
          </label>
          <label className="block text-sm font-medium text-slate-700">Số tài khoản mới
            <input inputMode="numeric" autoComplete="off" pattern="[0-9]{6,30}" minLength={6} maxLength={30} required value={bankForm.bankAccountNumber} onChange={(event) => updateField('bankAccountNumber', event.target.value.replace(/\D/g, ''))} className="mt-1 block w-full rounded-lg border border-slate-300 px-3 py-2 text-slate-900 outline-none focus:border-indigo-500 focus:ring-2 focus:ring-indigo-100" />
          </label>
          {formError && <p role="alert" className="text-sm text-red-700">{formError}</p>}
          <div className="flex flex-wrap gap-2">
            <button type="submit" disabled={saving} className="rounded-lg bg-indigo-600 px-4 py-2 text-sm font-semibold text-white hover:bg-indigo-700 disabled:opacity-50">{saving ? 'Đang lưu...' : 'Lưu thay đổi'}</button>
            <button type="button" disabled={saving} onClick={() => { setEditing(false); setBankForm(emptyBankForm); setFormError(''); }} className="inline-flex items-center gap-1 rounded-lg border border-slate-200 px-4 py-2 text-sm text-slate-700 hover:bg-slate-50 disabled:opacity-50"><X size={15} /> Hủy</button>
          </div>
        </form>}
        <div className="flex items-start gap-2 border-t border-slate-100 px-5 py-3 text-xs text-slate-500"><Building2 size={15} className="mt-0.5 shrink-0" />Tài khoản này được dùng cho các nghiệp vụ chi trả theo chính sách của đơn vị.</div>
      </article>
    </div>}
  </section>;
};
