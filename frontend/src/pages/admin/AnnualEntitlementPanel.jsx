import React, { useCallback, useEffect, useState } from 'react';
import { DatePicker, Form, Input, InputNumber, Select } from 'antd';
import dayjs from 'dayjs';
import { leaveApi } from '../../api/leaveApi';
import { userApi } from '../../api/userApi';
import { getErrorMessage } from '../../api/axiosClient';
import { ANNUAL_LEAVE_CATEGORY_OPTIONS } from '../../utils/displayLabels';

const BASE_DAYS = { NORMAL: 12, MINOR_OR_DISABLED_OR_HAZARDOUS: 14, ESPECIALLY_HAZARDOUS: 16 };

export const AnnualEntitlementPanel = ({ selectedUserId = null, selectedUserName = null, onSelectUser = null } = {}) => {
  const [employees, setEmployees] = useState([]);
  const [search, setSearch] = useState('');
  const [userId, setUserId] = useState(selectedUserId);
  const effectiveUserId = onSelectUser ? selectedUserId : userId;
  const handleUserChange = (nextId) => {
    if (onSelectUser) {
      onSelectUser(nextId);
    } else {
      setUserId(nextId);
    }
  };
  const [year, setYear] = useState(new Date().getFullYear());
  const [profile, setProfile] = useState(null);
  const [entitlement, setEntitlement] = useState(null);
  const [loading, setLoading] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [profileForm] = Form.useForm();
  const [entitlementForm] = Form.useForm();
  const qualifyingMonths = Form.useWatch('qualifyingMonths', entitlementForm);
  const categoryDays = profile?.category ? BASE_DAYS[profile.category] : undefined;
  const cutoff = dayjs(`${year}-12-31`).isAfter(dayjs()) ? dayjs() : dayjs(`${year}-12-31`);
  const seniorityDays = profile?.serviceStartDate && categoryDays != null
    ? Math.floor(Math.max(0, cutoff.diff(dayjs(profile.serviceStartDate), 'year')) / 5) : undefined;
  const proposedDays = categoryDays != null && seniorityDays != null && qualifyingMonths != null
    ? Math.ceil((categoryDays + seniorityDays) * qualifyingMonths / 12) : undefined;

  useEffect(() => {
    const timer = setTimeout(async () => {
      try {
        const page = await userApi.getUsersPaged({ page: 0, size: 50, search });
        setEmployees(page?.content || []);
      } catch (err) {
        setError(getErrorMessage(err, 'Không tải được danh sách nhân viên.'));
      }
    }, 250);
    return () => clearTimeout(timer);
  }, [search]);

  const load = useCallback(async () => {
    if (!effectiveUserId) { setProfile(null); setEntitlement(null); return; }
    setLoading(true);
    setError('');
    try {
      const [nextProfile, nextEntitlement] = await Promise.all([
        leaveApi.getEntitlementProfile(effectiveUserId),
        leaveApi.getAnnualEntitlement(effectiveUserId, year),
      ]);
      setProfile(nextProfile);
      setEntitlement(nextEntitlement);
      profileForm.setFieldsValue({
        serviceStartDate: nextProfile?.serviceStartDate ? dayjs(nextProfile.serviceStartDate) : null,
        category: nextProfile?.category || undefined,
        basis: nextProfile?.basis || '',
      });
      entitlementForm.setFieldsValue({
        qualifyingMonths: nextEntitlement?.qualifyingMonths ?? 12,
        verifiedLegacyRemainingDays: nextEntitlement?.verifiedLegacyRemainingDays ?? undefined,
        basis: nextEntitlement?.basis || '',
      });
    } catch (err) {
      setError(getErrorMessage(err, 'Không tải được căn cứ phép năm.'));
    } finally { setLoading(false); }
  }, [effectiveUserId, year, profileForm, entitlementForm]);

  useEffect(() => { load(); }, [load]);

  const saveProfile = async (values) => {
    setSaving(true); setError(''); setNotice('');
    try {
      await leaveApi.saveEntitlementProfile(effectiveUserId, {
        serviceStartDate: values.serviceStartDate.format('YYYY-MM-DD'),
        category: values.category,
        basis: values.basis.trim(),
      });
      setNotice('Đã lưu căn cứ thâm niên và nhóm quyền phép.');
      await load();
    } catch (err) { setError(getErrorMessage(err, 'Không lưu được hồ sơ quyền phép.')); }
    finally { setSaving(false); }
  };

  const certify = async (values) => {
    setSaving(true); setError(''); setNotice('');
    try {
      await leaveApi.certifyAnnualEntitlement(effectiveUserId, year, {
        qualifyingMonths: values.qualifyingMonths,
        verifiedLegacyRemainingDays: entitlement?.legacyUnverifiedOpeningDays == null
          ? null : values.verifiedLegacyRemainingDays,
        basis: values.basis.trim(),
      });
      setNotice('Đã xác nhận quyền phép năm.');
      await load();
    } catch (err) { setError(getErrorMessage(err, 'Không xác nhận được quyền phép năm.')); }
    finally { setSaving(false); }
  };

  const employeeOptions = employees.map((employee) => ({ value: employee.id, label: employee.fullName }));
  if (effectiveUserId && !employees.some((employee) => employee.id === effectiveUserId) && selectedUserName) {
    employeeOptions.unshift({ value: effectiveUserId, label: selectedUserName });
  }

  return <section className="rounded-2xl border border-slate-200 bg-white p-5 shadow-xs">
    <h3 className="text-sm font-semibold text-slate-800">Xác nhận quyền phép năm</h3>
    <p className="mt-1 text-xs text-slate-500">HR xác minh căn cứ trước khi cấp quyền. Số dư cũ chỉ là dữ liệu để đối chiếu.</p>
    <div className="mt-4 flex flex-wrap gap-3">
      <Select showSearch filterOption={false} onSearch={setSearch} value={effectiveUserId} onChange={handleUserChange}
        placeholder="Tìm nhân viên theo tên" className="min-w-64 flex-1" options={employeeOptions} />
      <InputNumber min={2000} max={new Date().getFullYear()} value={year} onChange={(value) => setYear(value || new Date().getFullYear())} aria-label="Năm phép" />
    </div>
    {loading && <p className="mt-3 text-xs text-slate-500">Đang tải căn cứ phép năm...</p>}
    {error && <p role="alert" className="mt-3 text-xs text-rose-700">{error}</p>}
    {notice && <p role="status" className="mt-3 text-xs text-emerald-700">{notice}</p>}
    {effectiveUserId && !loading && <div className="mt-4 grid gap-5 lg:grid-cols-2">
      <Form form={profileForm} layout="vertical" onFinish={saveProfile} className="rounded-xl border border-slate-200 p-4">
        <h4 className="mb-3 text-sm font-semibold text-slate-700">Căn cứ lao động</h4>
        <Form.Item name="serviceStartDate" label="Ngày bắt đầu tính thâm niên đã xác minh" rules={[{ required: true, message: 'Chọn ngày đã xác minh' }]}><DatePicker format="DD/MM/YYYY" className="w-full" /></Form.Item>
        <Form.Item name="category" label="Nhóm quyền phép" rules={[{ required: true, message: 'Chọn nhóm quyền phép' }]}><Select options={ANNUAL_LEAVE_CATEGORY_OPTIONS} /></Form.Item>
        <Form.Item name="basis" label="Căn cứ xác minh" rules={[{ required: true, whitespace: true, message: 'Nhập căn cứ xác minh' }]}><Input.TextArea rows={2} maxLength={1000} /></Form.Item>
        {profile?.verifiedAt && <p className="mb-3 text-xs text-slate-500">Xác minh lúc {new Date(profile.verifiedAt).toLocaleString('vi-VN')}</p>}
        <button type="submit" disabled={saving} className="rounded-lg bg-indigo-600 px-3 py-2 text-xs font-semibold text-white disabled:opacity-50">Lưu căn cứ</button>
      </Form>
      <Form form={entitlementForm} layout="vertical" onFinish={certify} className="rounded-xl border border-slate-200 p-4">
        <h4 className="mb-3 text-sm font-semibold text-slate-700">Quyền phép năm {year}</h4>
        {entitlement && <div className="mb-3 rounded-lg bg-slate-50 p-3 text-xs text-slate-700">
          <p>Định mức: {categoryDays ?? '—'} ngày; thâm niên: +{seniorityDays ?? '—'} ngày.</p>
          <p>Quyền tối thiểu theo số tháng đã chọn: {proposedDays ?? '—'} ngày.</p>
          <p>Số dư cũ chưa xác minh: {entitlement.legacyUnverifiedOpeningDays ?? 'Không có'} ngày.</p>
          {entitlement.certifiedAt && <p>Đã xác nhận lúc {new Date(entitlement.certifiedAt).toLocaleString('vi-VN')}.</p>}
        </div>}
        <Form.Item name="qualifyingMonths" label="Số tháng đủ điều kiện trong năm" rules={[{ required: true, message: 'Nhập số tháng đủ điều kiện' }]}><InputNumber min={0} max={12} precision={0} className="w-full" /></Form.Item>
        {entitlement?.legacyUnverifiedOpeningDays != null && <Form.Item name="verifiedLegacyRemainingDays" label="Số dư cũ đã đối chiếu còn lại" rules={[{ required: true, message: 'Nhập số dư đã đối chiếu, kể cả khi bằng 0' }]}><InputNumber min={0} max={proposedDays ?? undefined} precision={0} className="w-full" /></Form.Item>}
        <Form.Item name="basis" label="Căn cứ xác nhận kỳ phép" rules={[{ required: true, whitespace: true, message: 'Nhập căn cứ xác nhận' }]}><Input.TextArea rows={2} maxLength={1000} /></Form.Item>
        {profile?.verifiedAt ? (
          <button type="submit" disabled={saving} className="rounded-lg bg-indigo-600 px-3 py-2 text-xs font-semibold text-white disabled:opacity-50">Xác nhận quyền phép</button>
        ) : (
          <p className="text-xs text-amber-700">Vui lòng lưu căn cứ lao động trước khi xác nhận quyền phép năm.</p>
        )}
      </Form>
    </div>}
  </section>;
};
