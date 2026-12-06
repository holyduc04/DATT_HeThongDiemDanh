import React, { useCallback, useEffect, useRef, useState } from 'react';
import { Alert, App, Button, DatePicker, Form, Input, InputNumber, Select, Switch, Table, Tabs } from 'antd';
import dayjs from 'dayjs';
import { useLocation } from 'react-router-dom';
import { compensationApi } from '../../api/compensationApi';
import { organizationApi } from '../../api/organizationApi';
import { metadataApi } from '../../api/metadataApi';
import { useAuth } from '../../context/AuthContext';
import { ALLOWANCE_DOMAIN_OPTIONS, getAllowanceDomainLabel, getCitizenshipLabel, getContractKindLabel, getSalaryDecisionStatusLabel } from '../../utils/displayLabels';

const money = (value) => Number(value || 0).toLocaleString('vi-VN') + ' đ';
const percent = (value) => `${(Number(value || 0) * 100).toLocaleString('vi-VN', { maximumFractionDigits: 3 })}%`;
const date = (value) => value ? dayjs(value).format('DD/MM/YYYY') : 'Không giới hạn';

export const CompensationPolicies = () => {
  const location = useLocation();
  const onboarding = Boolean(location.state?.onboarding);
  const onboardingJobTitleId = location.state?.jobTitleId || null;
  const onboardingDomain = location.state?.domain || null;
  const { message } = App.useApp();
  const { hasPermission, user } = useAuth();
  const canApproveSalary = hasPermission('salary:change_approve');
  const canPublishAllowance = hasPermission('allowance:policy_approve');
  const canManageEnrollment = hasPermission('insurance:enrollment_manage');
  const canDeclareInsurance = hasPermission('insurance:declaration_approve');
  const canReadContractSalary = hasPermission('contract:salary_read');
  const canReadSalary = canReadContractSalary || canApproveSalary;
  const canReadEnrollment = canReadContractSalary || canManageEnrollment || canDeclareInsurance;
  const canReadDeclarations = canReadContractSalary || canDeclareInsurance;
  const canReadInsurancePolicy = hasPermission('contract:salary_read') || hasPermission('payroll:read_all') || canManageEnrollment || canDeclareInsurance;
  const canReadAllowancePolicy = canReadInsurancePolicy || canPublishAllowance;
  const canSeePolicies = canReadInsurancePolicy || canReadAllowancePolicy;
  const canPropose = hasPermission('contract:salary_propose');
  const [insuranceRules, setInsuranceRules] = useState([]);
  const [allowanceRules, setAllowanceRules] = useState([]);
  const [jobTitles, setJobTitles] = useState([]);
  const [jobTitleId, setJobTitleId] = useState(onboardingJobTitleId);
  const [onboardingAllowanceRules, setOnboardingAllowanceRules] = useState([]);
  const [onboardingAllowanceLoading, setOnboardingAllowanceLoading] = useState(Boolean(onboardingJobTitleId));
  const [branches, setBranches] = useState([]);
  const [branchId, setBranchId] = useState(null);
  const [branchWageRules, setBranchWageRules] = useState([]);
  const [employees, setEmployees] = useState([]);
  const [employeeGrants, setEmployeeGrants] = useState({});
  const [employeeId, setEmployeeId] = useState(() => location.state?.employee?.id || null);
  const hasEmployeePermission = useCallback((id, grant) => Boolean(id && employeeGrants[id]?.includes(grant)), [employeeGrants]);
  const selectedCanReadSalary = hasEmployeePermission(employeeId, 'contract:salary_read') || hasEmployeePermission(employeeId, 'salary:change_approve');
  const selectedCanPropose = hasEmployeePermission(employeeId, 'contract:salary_propose');
  const selectedCanApproveSalary = hasEmployeePermission(employeeId, 'salary:change_approve');
  const selectedCanReadEnrollment = hasEmployeePermission(employeeId, 'contract:salary_read') || hasEmployeePermission(employeeId, 'insurance:enrollment_manage') || hasEmployeePermission(employeeId, 'insurance:declaration_approve');
  const selectedCanManageEnrollment = hasEmployeePermission(employeeId, 'insurance:enrollment_manage');
  const selectedCanReadDeclarations = hasEmployeePermission(employeeId, 'contract:salary_read') || hasEmployeePermission(employeeId, 'insurance:declaration_approve');
  const selectedCanDeclareInsurance = hasEmployeePermission(employeeId, 'insurance:declaration_approve');
  const [salaryDecisions, setSalaryDecisions] = useState([]);
  const [enrollments, setEnrollments] = useState([]);
  const [declarations, setDeclarations] = useState([]);
  const [declarationMonth, setDeclarationMonth] = useState(dayjs().startOf('month'));
  const [salaryLoading, setSalaryLoading] = useState(false);
  const [enrollmentLoading, setEnrollmentLoading] = useState(false);
  const [activeTab, setActiveTab] = useState(onboarding || !canSeePolicies ? 'salary' : 'policies');
  const salaryRequest = useRef(0);
  const enrollmentRequest = useRef(0);
  const declarationRequest = useRef(0);
  const [loading, setLoading] = useState(false);
  const [saving, setSaving] = useState(false);
  const [allowanceForm] = Form.useForm();
  const [salaryForm] = Form.useForm();
  const [enrollmentForm] = Form.useForm();
  const [declarationForm] = Form.useForm();
  const contractKind = Form.useWatch('contractKind', enrollmentForm);
  const citizenship = Form.useWatch('citizenship', enrollmentForm);
  const pensionRecipient = Form.useWatch('pensionRecipient', enrollmentForm);
  const contractStartDate = Form.useWatch('contractStartDate', enrollmentForm);
  const contractEndDate = Form.useWatch('contractEndDate', enrollmentForm);
  const needsSeparateReview = citizenship === 'FOREIGN' || pensionRecipient === true
    || (contractStartDate && contractEndDate && contractEndDate.isBefore(contractStartDate.add(1, 'month')));

  const loadInsuranceRules = useCallback(async () => {
    if (!canReadInsurancePolicy) return;
    try {
      setInsuranceRules(await compensationApi.getInsuranceRules() || []);
    } catch {
      message.error('Không tải được quy định bảo hiểm.');
    }
  }, [canReadInsurancePolicy, message]);

  const loadAllowanceRules = useCallback(async (id) => {
    if (!id || !canReadAllowancePolicy) return;
    try {
      setAllowanceRules(await compensationApi.getAllowanceRules(id) || []);
    } catch {
      setAllowanceRules([]);
      message.error('Không tải được quy định phụ cấp của chức danh.');
    }
  }, [canReadAllowancePolicy, message]);

  const loadSalaryDecisions = useCallback(async (id) => {
    const request = ++salaryRequest.current;
    setSalaryDecisions([]);
    if (!id || !(hasEmployeePermission(id, 'contract:salary_read') || hasEmployeePermission(id, 'salary:change_approve'))) { setSalaryLoading(false); return; }
    setSalaryLoading(true);
    try {
      const rows = await compensationApi.getSalaryDecisions(id);
      if (request === salaryRequest.current) setSalaryDecisions(rows || []);
    } catch {
      if (request === salaryRequest.current) message.error('Không tải được lịch sử quyết định lương.');
    } finally { if (request === salaryRequest.current) setSalaryLoading(false); }
  }, [hasEmployeePermission, message]);

  const loadBranchWageRules = useCallback(async (id) => {
    if (!id || !canReadInsurancePolicy) return;
    try {
      setBranchWageRules(await compensationApi.getBranchWageRules(id) || []);
    } catch {
      setBranchWageRules([]);
      message.error('Không tải được mức lương vùng của chi nhánh.');
    }
  }, [canReadInsurancePolicy, message]);

  const loadEnrollments = useCallback(async (id) => {
    const request = ++enrollmentRequest.current;
    setEnrollments([]);
    if (!id || !(hasEmployeePermission(id, 'contract:salary_read') || hasEmployeePermission(id, 'insurance:enrollment_manage') || hasEmployeePermission(id, 'insurance:declaration_approve'))) { setEnrollmentLoading(false); return; }
    setEnrollmentLoading(true);
    try {
      const rows = await compensationApi.getInsuranceEnrollments(id);
      if (request === enrollmentRequest.current) setEnrollments(rows || []);
    } catch {
      if (request === enrollmentRequest.current) message.error('Không tải được hồ sơ bảo hiểm của nhân viên.');
    } finally { if (request === enrollmentRequest.current) setEnrollmentLoading(false); }
  }, [hasEmployeePermission, message]);

  const loadDeclarations = useCallback(async (id, selectedMonth) => {
    const request = ++declarationRequest.current;
    setDeclarations([]);
    if (!id || !(hasEmployeePermission(id, 'contract:salary_read') || hasEmployeePermission(id, 'insurance:declaration_approve'))) return;
    try {
      const rows = await compensationApi.getInsuranceDeclarations(id, selectedMonth.year(), selectedMonth.month() + 1);
      if (request === declarationRequest.current) setDeclarations(rows || []);
    } catch {
      if (request === declarationRequest.current) message.error('Không tải được kê khai căn cứ bảo hiểm của tháng.');
    }
  }, [hasEmployeePermission, message]);

  const loadEmployees = useCallback(async () => {
    const grants = [
      canReadContractSalary && 'contract:salary_read',
      canPropose && 'contract:salary_propose',
      canApproveSalary && 'salary:change_approve',
      canManageEnrollment && 'insurance:enrollment_manage',
      canDeclareInsurance && 'insurance:declaration_approve',
    ].filter(Boolean);
    if (!grants.length) return;
    const results = await Promise.allSettled(grants.map((grant) => compensationApi.getEmployeeOptions(grant)));
    const options = new Map();
    const access = {};
    results.forEach((result, index) => {
      if (result.status !== 'fulfilled') return;
      (result.value || []).forEach((item) => {
        options.set(item.id, item);
        access[item.id] = [...(access[item.id] || []), grants[index]];
      });
    });
    setEmployees([...options.values()]);
    setEmployeeGrants(access);
    setEmployeeId((current) => current && !options.has(current) ? null : current);
    if (results.every((result) => result.status === 'rejected')) message.error('Không tải được danh sách nhân viên theo phạm vi quyền.');
  }, [canReadContractSalary, canPropose, canApproveSalary, canManageEnrollment, canDeclareInsurance, message]);

  useEffect(() => {
    setLoading(true);
    Promise.all([
      loadInsuranceRules(),
      metadataApi.getAllJobTitles(true).then((items) => {
        const titles = items || [];
        setJobTitles(titles);
        if (titles.length) setJobTitleId((current) => current || titles[0].id);
      }).catch(() => message.error('Không tải được danh sách chức vụ.')),
      (canReadInsurancePolicy ? organizationApi.getCatalog().then((catalog) => catalog.branches) : Promise.resolve([])).then((items) => {
        const activeBranches = (items || []).filter((item) => item.status === 'ACTIVE');
        setBranches(activeBranches);
        if (activeBranches.length) setBranchId(activeBranches[0].id);
      }).catch(() => message.error('Không tải được danh sách chi nhánh.')),
      loadEmployees(),
    ]).finally(() => setLoading(false));
  }, [loadInsuranceRules, loadEmployees, canReadInsurancePolicy, message]);

  useEffect(() => { loadAllowanceRules(jobTitleId); }, [jobTitleId, loadAllowanceRules]);
  useEffect(() => {
    if (!onboardingJobTitleId || !canReadAllowancePolicy) return;
    let active = true;
    compensationApi.getAllowanceRules(onboardingJobTitleId)
      .then((rows) => { if (active) setOnboardingAllowanceRules(rows || []); })
      .catch(() => { if (active) message.error('Không kiểm tra được phụ cấp chức danh.'); })
      .finally(() => { if (active) setOnboardingAllowanceLoading(false); });
    return () => { active = false; };
  }, [onboardingJobTitleId, canReadAllowancePolicy, message]);
  useEffect(() => { loadBranchWageRules(branchId); }, [branchId, loadBranchWageRules]);
  useEffect(() => { loadSalaryDecisions(employeeId); }, [employeeId, loadSalaryDecisions]);
  useEffect(() => { loadEnrollments(employeeId); }, [employeeId, loadEnrollments]);
  useEffect(() => { loadDeclarations(employeeId, declarationMonth); }, [employeeId, declarationMonth, loadDeclarations]);

  const saveAllowance = async (values) => {
    setSaving(true);
    try {
      await compensationApi.publishAllowanceRule({
        ...values,
        jobTitleId,
        effectiveFrom: values.effectiveFrom.format('YYYY-MM-DD'),
      });
      allowanceForm.resetFields();
      await loadAllowanceRules(jobTitleId);
      message.success('Đã ban hành phụ cấp chức danh.');
    } catch {
      message.error('Không thể ban hành phụ cấp. Kiểm tra ngày hiệu lực và căn cứ quyết định.');
    } finally { setSaving(false); }
  };

  const saveEnrollment = async (values) => {
    if (!employeeId || !selectedCanManageEnrollment) return;
    if (needsSeparateReview) {
      message.warning('Trường hợp này cần thẩm định bảo hiểm riêng theo hợp đồng và quy định áp dụng.');
      return;
    }
    setSaving(true);
    try {
      await compensationApi.publishInsuranceEnrollment(employeeId, {
        userId: employeeId,
        effectiveFrom: values.effectiveFrom.format('YYYY-MM-DD'),
        contractKind: values.contractKind,
        citizenship: values.citizenship,
        pensionRecipient: Boolean(values.pensionRecipient),
        contractStartDate: values.contractStartDate.format('YYYY-MM-DD'),
        contractEndDate: values.contractEndDate?.format('YYYY-MM-DD') || null,
        contractReference: values.contractReference.trim(),
      });
      enrollmentForm.resetFields();
      await loadEnrollments(employeeId);
      message.success('Đã cập nhật hồ sơ tham gia bảo hiểm theo hợp đồng.');
    } catch {
      message.error('Không thể cập nhật hồ sơ bảo hiểm. Kiểm tra hợp đồng và căn cứ pháp lý.');
    } finally { setSaving(false); }
  };

  const declareInsurance = async (values) => {
    if (!employeeId || !selectedCanDeclareInsurance) return;
    setSaving(true);
    try {
      await compensationApi.publishInsuranceDeclaration(employeeId, {
        year: declarationMonth.year(),
        month: declarationMonth.month() + 1,
        basisEffectiveDate: values.basisEffectiveDate.format('YYYY-MM-DD'),
        declarationReference: values.declarationReference.trim(),
      });
      declarationForm.resetFields();
      await loadDeclarations(employeeId, declarationMonth);
      message.success('Đã ghi nhận kê khai căn cứ bảo hiểm.');
    } catch {
      message.error('Không thể kê khai căn cứ bảo hiểm. Kiểm tra quyết định lương, phụ cấp, hợp đồng và ngày hiệu lực.');
    } finally { setSaving(false); }
  };

  const proposeSalary = async (values) => {
    if (!employeeId || !selectedCanPropose) return;
    setSaving(true);
    try {
      await compensationApi.proposeSalary(employeeId, {
        baseSalary: values.baseSalary,
        effectiveDate: values.effectiveDate.format('YYYY-MM-DD'),
        decisionReference: values.decisionReference.trim(),
      });
      salaryForm.resetFields();
      await loadSalaryDecisions(employeeId);
      message.success('Đã gửi đề xuất lương để phê duyệt.');
    } catch {
      message.error('Không thể tạo đề xuất lương. Kiểm tra mức lương, ngày hiệu lực và phạm vi nhân sự.');
    } finally { setSaving(false); }
  };

  const approveSalary = async (id) => {
    if (!selectedCanApproveSalary) return;
    setSaving(true);
    try {
      await compensationApi.approveSalary(id);
      await loadSalaryDecisions(employeeId);
      message.success('Đã phê duyệt quyết định lương.');
    } catch {
      message.error('Không thể phê duyệt quyết định lương. Người đề xuất không được tự phê duyệt.');
    } finally { setSaving(false); }
  };

  const insuranceColumns = [
    { title: 'Hiệu lực', key: 'dates', render: (_, row) => `${date(row.effectiveFrom)} – ${date(row.effectiveTo)}` },
    { title: 'Người lao động', key: 'employee', render: (_, row) => <span>BHXH {percent(row.employeeSocialRate)} · BHYT {percent(row.employeeHealthRate)} · BHTN {percent(row.employeeUnemploymentRate)}</span> },
    { title: 'Doanh nghiệp', key: 'employer', render: (_, row) => <span>BHXH {percent(row.employerSocialRate)} · BHYT {percent(row.employerHealthRate)} · BHTN {percent(row.employerUnemploymentRate)}</span> },
    { title: 'Căn cứ pháp lý', dataIndex: 'legalReference', key: 'legalReference', render: (value) => <span title={value}>{value || 'Chưa xác định'}</span> },
  ];

  const allowanceColumns = [
    { title: 'Miền áp dụng', dataIndex: 'domain', key: 'domain', render: getAllowanceDomainLabel },
    { title: 'Hiệu lực', key: 'dates', render: (_, row) => `${date(row.effectiveFrom)} – ${date(row.effectiveTo)}` },
    { title: 'Mức phụ cấp/tháng', dataIndex: 'monthlyAmount', key: 'monthlyAmount', render: money },
    { title: 'Quyết định', dataIndex: 'decisionReference', key: 'decisionReference', render: (value) => <span title={value}>{value || 'Chưa xác định'}</span> },
    { title: 'Căn cứ pháp lý', dataIndex: 'legalReference', key: 'legalReference', render: (value) => <span title={value}>{value || 'Chưa xác định'}</span> },
  ];

  const salaryColumns = [
    { title: 'Hiệu lực', dataIndex: 'effectiveDate', key: 'effectiveDate', render: date },
    { title: 'Lương hợp đồng', dataIndex: 'baseSalary', key: 'baseSalary', render: money },
    { title: 'Trạng thái', dataIndex: 'status', key: 'status', render: getSalaryDecisionStatusLabel },
    { title: 'Quyết định', dataIndex: 'decisionReference', key: 'decisionReference', render: (value) => <span title={value}>{value || 'Chưa xác định'}</span> },
    { title: 'Thao tác', key: 'action', render: (_, row) => selectedCanApproveSalary && row.status === 'PENDING_APPROVAL' && Number(row.proposedBy) !== Number(user?.id) ? <Button disabled={saving} onClick={() => approveSalary(row.id)}>Phê duyệt</Button> : null },
  ];

  const branchWageColumns = [
    { title: 'Hiệu lực', key: 'dates', render: (_, row) => `${date(row.effectiveFrom)} – ${date(row.effectiveTo)}` },
    { title: 'Lương tối thiểu vùng', dataIndex: 'minimumMonthlyWage', key: 'minimumMonthlyWage', render: money },
    { title: 'Trần BHTN', dataIndex: 'unemploymentMaximumBasis', key: 'unemploymentMaximumBasis', render: money },
    { title: 'Căn cứ pháp lý', dataIndex: 'legalReference', key: 'legalReference', render: (value) => <span title={value}>{value || 'Chưa xác định'}</span> },
  ];

  const enrollmentColumns = [
    { title: 'Hiệu lực', key: 'dates', render: (_, row) => `${date(row.effectiveFrom)} – ${date(row.effectiveTo)}` },
    { title: 'Loại hợp đồng', dataIndex: 'contractKind', key: 'contractKind', render: getContractKindLabel },
    { title: 'Quốc tịch', dataIndex: 'citizenship', key: 'citizenship', render: getCitizenshipLabel },
    { title: 'Hưởng lương hưu', dataIndex: 'pensionRecipient', key: 'pensionRecipient', render: (value) => value ? 'Có' : 'Không' },
    { title: 'BHXH', dataIndex: 'socialInsurance', key: 'socialInsurance', render: (value) => value ? 'Tham gia' : 'Không tham gia' },
    { title: 'BHYT', dataIndex: 'healthInsurance', key: 'healthInsurance', render: (value) => value ? 'Tham gia' : 'Không tham gia' },
    { title: 'BHTN', dataIndex: 'unemploymentInsurance', key: 'unemploymentInsurance', render: (value) => value ? 'Tham gia' : 'Không tham gia' },
    { title: 'Hợp đồng', dataIndex: 'contractReference', key: 'contractReference', render: (value) => <span title={value}>{value || 'Chưa xác định'}</span> },
    { title: 'Căn cứ pháp lý', dataIndex: 'legalReference', key: 'legalReference', render: (value) => <span title={value}>{value || 'Chưa xác định'}</span> },
  ];

  const declarationColumns = [
    { title: 'Ngày căn cứ', dataIndex: 'basisEffectiveDate', key: 'basisEffectiveDate', render: date },
    { title: 'Căn cứ đóng', dataIndex: 'insuranceBasis', key: 'insuranceBasis', render: money },
    { title: 'Người lao động đóng', dataIndex: 'employeeInsurance', key: 'employeeInsurance', render: money },
    { title: 'Doanh nghiệp đóng', dataIndex: 'employerInsurance', key: 'employerInsurance', render: money },
    { title: 'Số kê khai', dataIndex: 'declarationReference', key: 'declarationReference', render: (value) => <span title={value}>{value || 'Chưa xác định'}</span> },
  ];

  const today = dayjs().format('YYYY-MM-DD');
  const hasEffectiveSalary = salaryDecisions.some((item) => item.status === 'ACTIVE' && item.effectiveDate <= today);
  const hasFutureSalary = salaryDecisions.some((item) => item.status === 'ACTIVE' && item.effectiveDate > today);
  const hasPendingSalary = salaryDecisions.some((item) => item.status === 'PENDING_APPROVAL');
  const hasEffectiveEnrollment = enrollments.some((item) => item.effectiveFrom <= today && (!item.effectiveTo || item.effectiveTo >= today));
  const hasFutureEnrollment = enrollments.some((item) => item.effectiveFrom > today);
  const hasEffectiveAllowance = onboardingAllowanceRules.some((item) =>
    (item.domain === onboardingDomain || item.domain === 'ALL') && item.effectiveFrom <= today && (!item.effectiveTo || item.effectiveTo >= today));
  const hasFutureAllowance = onboardingAllowanceRules.some((item) =>
    (item.domain === onboardingDomain || item.domain === 'ALL') && item.effectiveFrom > today);

  const policyTab = <div className="space-y-6">
    {canReadInsurancePolicy && <>
    <section className="bg-white border border-slate-200 rounded-2xl p-5 space-y-4">
      <div><h3 className="font-bold text-slate-800">Quy định bảo hiểm</h3><p className="text-xs text-slate-500">Tỷ lệ và trần theo văn bản pháp luật, lưu theo ngày hiệu lực cùng căn cứ áp dụng.</p></div>
      <Table rowKey="id" loading={loading} columns={insuranceColumns} dataSource={insuranceRules} pagination={{ pageSize: 5 }} scroll={{ x: 900 }} size="small" />
      <Alert type="info" showIcon message="Tỷ lệ và trần bảo hiểm được công bố theo văn bản pháp luật đã đối chiếu; không chỉnh sửa tại màn hình này." />
    </section>
    <section className="bg-white border border-slate-200 rounded-2xl p-5 space-y-4">
      <div><h3 className="font-bold text-slate-800">Lương tối thiểu vùng theo chi nhánh</h3><p className="text-xs text-slate-500">Mức tối thiểu và trần BHTN áp dụng theo nơi làm việc của nhân viên.</p></div>
      <Select className="w-full md:w-80" placeholder="Chọn chi nhánh" value={branchId} onChange={setBranchId} options={branches.map((item) => ({ value: item.id, label: item.branchName }))} />
      <Table rowKey="id" columns={branchWageColumns} dataSource={branchWageRules} pagination={{ pageSize: 5 }} scroll={{ x: 720 }} size="small" />
    </section>
    </>}
    {canReadAllowancePolicy &&
    <section className="bg-white border border-slate-200 rounded-2xl p-5 space-y-4">
      <div><h3 className="font-bold text-slate-800">Phụ cấp theo chức danh</h3><p className="text-xs text-slate-500">Công ty ban hành khoản cố định hằng tháng theo chức danh. Khoản này được tính vào căn cứ đóng bảo hiểm theo quy định áp dụng.</p></div>
      <Select className="w-full md:w-80" placeholder="Chọn chức danh" value={jobTitleId} onChange={setJobTitleId} options={jobTitles.map((item) => ({ value: item.id, label: item.titleName }))} />
      <Table rowKey="id" columns={allowanceColumns} dataSource={allowanceRules} pagination={{ pageSize: 5 }} scroll={{ x: 900 }} size="small" />
      {canPublishAllowance && jobTitleId && <Form form={allowanceForm} layout="vertical" initialValues={{ domain: 'ALL' }} onFinish={saveAllowance} className="border-t border-slate-100 pt-4">
        <h4 className="font-semibold text-sm mb-3">Ban hành mức phụ cấp mới</h4>
        <div className="grid grid-cols-1 md:grid-cols-2 gap-x-4">
          <Form.Item name="domain" label="Miền áp dụng" rules={[{ required: true, message: 'Chọn miền áp dụng' }]}><Select options={ALLOWANCE_DOMAIN_OPTIONS} /></Form.Item>
          <Form.Item name="monthlyAmount" label="Mức phụ cấp/tháng (đ)" rules={[{ required: true, message: 'Nhập mức phụ cấp' }]}><InputNumber className="w-full" min={0} precision={0} /></Form.Item>
          <Form.Item name="effectiveFrom" label="Ngày hiệu lực" rules={[{ required: true, message: 'Chọn ngày hiệu lực' }]}><DatePicker className="w-full" format="DD/MM/YYYY" /></Form.Item>
          <Form.Item name="decisionReference" label="Quyết định của công ty" rules={[{ required: true, whitespace: true, message: 'Nhập số quyết định' }]}><Input /></Form.Item>
        </div>
        <Button type="primary" htmlType="submit" loading={saving}>Ban hành phụ cấp</Button>
      </Form>}
    </section>
    }
  </div>;

  const salaryTab = <section className="bg-white border border-slate-200 rounded-2xl p-5 space-y-4">
    <div><h3 className="font-bold text-slate-800">Quyết định lương cá nhân</h3><p className="text-xs text-slate-500">Lương hợp đồng được đề xuất, phê duyệt và lưu lịch sử riêng với hồ sơ tài khoản.</p></div>
    <Select
      showSearch
      optionFilterProp="label"
      className="w-full md:w-96"
      placeholder="Tìm nhân viên theo tên"
      value={employeeId}
      onChange={setEmployeeId}
      options={employees.map((item) => ({ value: item.id, label: item.fullName }))}
    />
    {employeeId && selectedCanReadSalary && <Table rowKey="id" columns={salaryColumns} dataSource={salaryDecisions} pagination={{ pageSize: 5 }} scroll={{ x: 720 }} size="small" />}
    {selectedCanPropose && <Form form={salaryForm} layout="vertical" onFinish={proposeSalary} className="border-t border-slate-100 pt-4">
      <h4 className="font-semibold text-sm mb-3">Đề xuất mức lương hợp đồng</h4>
      <div className="grid grid-cols-1 md:grid-cols-3 gap-x-4">
        <Form.Item name="baseSalary" label="Lương hợp đồng (đ)" rules={[{ required: true, message: 'Nhập mức lương' }]}><InputNumber className="w-full" min={0} precision={0} /></Form.Item>
        <Form.Item name="effectiveDate" label="Ngày hiệu lực" rules={[{ required: true, message: 'Chọn ngày hiệu lực' }]}><DatePicker className="w-full" format="DD/MM/YYYY" /></Form.Item>
        <Form.Item name="decisionReference" label="Số hợp đồng/quyết định" rules={[{ required: true, whitespace: true, message: 'Nhập căn cứ quyết định' }]}><Input /></Form.Item>
      </div>
      <Button type="primary" htmlType="submit" loading={saving}>Gửi đề xuất lương</Button>
    </Form>}
    {employeeId && selectedCanReadEnrollment && <div className="border-t border-slate-100 pt-5 space-y-3">
      <h4 className="font-semibold text-sm">Tham gia bảo hiểm theo hợp đồng</h4>
      {enrollments.length === 0 && <Alert type="warning" showIcon message="Chưa có hồ sơ tham gia bảo hiểm. Cần xác định theo hợp đồng trước khi tính lương." />}
      <Table rowKey="id" columns={enrollmentColumns} dataSource={enrollments} pagination={{ pageSize: 5 }} scroll={{ x: 900 }} size="small" />
      {selectedCanManageEnrollment && <Form form={enrollmentForm} layout="vertical" onFinish={saveEnrollment} className="border-t border-slate-100 pt-4">
        <h4 className="font-semibold text-sm mb-3">Cập nhật chế độ tham gia</h4>
        <div className="grid grid-cols-1 md:grid-cols-2 gap-x-4">
          <Form.Item name="effectiveFrom" label="Ngày hiệu lực" rules={[{ required: true, message: 'Chọn ngày hiệu lực' }]}><DatePicker className="w-full" format="DD/MM/YYYY" /></Form.Item>
          <Form.Item name="contractKind" label="Loại hợp đồng" rules={[{ required: true, message: 'Chọn loại hợp đồng' }]}><Select options={[{ value: 'LABOR_CONTRACT', label: getContractKindLabel('LABOR_CONTRACT') }, { value: 'SEPARATE_PROBATION', label: getContractKindLabel('SEPARATE_PROBATION') }]} /></Form.Item>
          <Form.Item name="citizenship" label="Quốc tịch" rules={[{ required: true, message: 'Chọn quốc tịch' }]}><Select options={[{ value: 'VIETNAMESE', label: getCitizenshipLabel('VIETNAMESE') }, { value: 'FOREIGN', label: getCitizenshipLabel('FOREIGN') }]} /></Form.Item>
          <Form.Item name="pensionRecipient" label="Đang hưởng lương hưu" valuePropName="checked" initialValue={false}><Switch /></Form.Item>
          <Form.Item name="contractStartDate" label="Ngày bắt đầu hợp đồng" rules={[{ required: true, message: 'Chọn ngày bắt đầu' }]}><DatePicker className="w-full" format="DD/MM/YYYY" /></Form.Item>
          <Form.Item name="contractEndDate" label="Ngày kết thúc hợp đồng (nếu có)"><DatePicker className="w-full" format="DD/MM/YYYY" /></Form.Item>
          <Form.Item name="contractReference" label="Số hợp đồng" rules={[{ required: true, whitespace: true, message: 'Nhập số hợp đồng' }]}><Input /></Form.Item>
        </div>
        {needsSeparateReview && <Alert className="mb-3" type="warning" showIcon message="Trường hợp này cần thẩm định bảo hiểm riêng; chưa thể ghi nhận tự động tại đây." />}
        <Button type="primary" htmlType="submit" loading={saving} disabled={Boolean(needsSeparateReview)}>Lưu hồ sơ bảo hiểm</Button>
      </Form>}
    </div>}
    {employeeId && selectedCanReadDeclarations && <div className="border-t border-slate-100 pt-5 space-y-3">
      <h4 className="font-semibold text-sm">Kê khai căn cứ bảo hiểm theo tháng</h4>
      <DatePicker picker="month" value={declarationMonth} onChange={(value) => { if (value) setDeclarationMonth(value.startOf('month')); }} format="MM/YYYY" />
      <Table rowKey="id" columns={declarationColumns} dataSource={declarations} pagination={{ pageSize: 5 }} scroll={{ x: 850 }} size="small" />
      {selectedCanDeclareInsurance && <Form form={declarationForm} layout="vertical" onFinish={declareInsurance} className="border-t border-slate-100 pt-4">
        <p className="text-xs text-slate-500 mb-3">Hệ thống tự tính mức đóng từ quyết định lương, phụ cấp và quy định hiệu lực tại ngày kê khai.</p>
        <div className="grid grid-cols-1 md:grid-cols-2 gap-x-4">
          <Form.Item name="basisEffectiveDate" label="Ngày căn cứ trong tháng" rules={[{ required: true, message: 'Chọn ngày căn cứ' }]}><DatePicker className="w-full" format="DD/MM/YYYY" /></Form.Item>
          <Form.Item name="declarationReference" label="Số kê khai" rules={[{ required: true, whitespace: true, message: 'Nhập số kê khai' }]}><Input /></Form.Item>
        </div>
        <Button type="primary" htmlType="submit" loading={saving}>Kê khai căn cứ bảo hiểm</Button>
      </Form>}
    </div>}
  </section>;

  return <div className="space-y-5 pb-12">
    <header className="bg-white border border-slate-200 rounded-2xl p-5"><h2 className="text-xl font-bold text-slate-800">Lương và chế độ nhân viên</h2><p className="text-sm text-slate-500 mt-1">Quản lý phụ cấp theo chức danh, quy định bảo hiểm và quyết định lương có hiệu lực.</p></header>
    {onboarding && <Alert
      type="info"
      showIcon
      message="Tài khoản đã được tạo; chế độ nhân viên cần được hoàn tất riêng"
      description={<div className="space-y-1 text-sm">
        <div>Quyết định lương: {!selectedCanReadSalary ? 'Cần quyền đọc lương trong phạm vi nhân viên để kiểm tra' : salaryLoading ? 'Đang kiểm tra' : hasEffectiveSalary ? 'Đã có mức hiệu lực' : hasFutureSalary ? 'Đã duyệt, chờ ngày hiệu lực' : hasPendingSalary ? 'Đang chờ phê duyệt' : 'Chưa có mức được duyệt. Nhân sự cần gửi đề xuất ở bên dưới.'}</div>
        <div>Tham gia bảo hiểm: {!selectedCanReadEnrollment ? 'Cần quyền đọc hồ sơ bảo hiểm trong phạm vi nhân viên để kiểm tra' : enrollmentLoading ? 'Đang kiểm tra' : hasEffectiveEnrollment ? 'Đã có hồ sơ hiệu lực' : hasFutureEnrollment ? 'Đã có hồ sơ chờ ngày hiệu lực' : 'Chưa có hồ sơ hiệu lực. Người có quyền cần xác định theo hợp đồng.'}</div>
        <div>Phụ cấp chức danh: {!onboardingJobTitleId ? 'Chưa xác định chức danh' : onboardingAllowanceLoading ? 'Đang kiểm tra' : hasEffectiveAllowance ? 'Đã có quy định hiệu lực' : hasFutureAllowance ? 'Đã có quy định chờ ngày hiệu lực' : 'Chưa có quy định hiệu lực. Xem tab chính sách để ban hành theo chức danh.'}</div>
      </div>}
    />}
    <Tabs activeKey={activeTab} onChange={setActiveTab} items={[
      ...(canSeePolicies ? [{ key: 'policies', label: 'Chính sách phụ cấp & bảo hiểm', children: policyTab }] : []),
      ...(canReadSalary || canPropose || canReadEnrollment || canReadDeclarations ? [{ key: 'salary', label: 'Quyết định lương', children: salaryTab }] : []),
    ]} />
  </div>;
};
