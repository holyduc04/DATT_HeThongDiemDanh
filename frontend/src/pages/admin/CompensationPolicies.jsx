import React, { useCallback, useEffect, useRef, useState } from 'react';
import { Alert, App, Button, DatePicker, Form, Input, InputNumber, Select, Switch, Table, Tabs } from 'antd';
import dayjs from 'dayjs';
import { useLocation } from 'react-router-dom';
import { compensationApi } from '../../api/compensationApi';
import { getErrorMessage, UI_MESSAGES } from '../../api/axiosClient';
import { organizationApi } from '../../api/organizationApi';
import { policyApi } from '../../api/policyApi';
import { AnnualEntitlementPanel } from './AnnualEntitlementPanel';
import { useAuth } from '../../context/AuthContext';
import { ALLOWANCE_DOMAIN_OPTIONS, getAllowanceDomainLabel, getCitizenshipLabel, getContractKindLabel, getSalaryDecisionStatusLabel } from '../../utils/displayLabels';

const money = (value) => Number(value || 0).toLocaleString('vi-VN') + ' đ';
const percent = (value) => `${(Number(value || 0) * 100).toLocaleString('vi-VN', { maximumFractionDigits: 3 })}%`;
const date = (value) => value ? dayjs(value).format('DD/MM/YYYY') : 'Không giới hạn';

export const CompensationPolicies = () => {
  const location = useLocation();
  const onboarding = Boolean(location.state?.onboarding);
  const { message } = App.useApp();
  const { hasPermission, user } = useAuth();
  const canApproveSalary = hasPermission('salary:change_approve');
  const canPublishAllowance = hasPermission('allowance:policy_approve');
  const canManagePolicy = hasPermission('policy:manage');
  const canManageRolePolicy = canPublishAllowance || canApproveSalary || canManagePolicy;
  const canManageEnrollment = hasPermission('insurance:enrollment_manage');
  const canDeclareInsurance = hasPermission('insurance:declaration_approve');
  const canReadContractSalary = hasPermission('contract:salary_read');
  const canReadSalary = canReadContractSalary || canApproveSalary;
  const canReadEnrollment = canReadContractSalary || canManageEnrollment || canDeclareInsurance;
  const canReadDeclarations = canReadContractSalary || canDeclareInsurance;
  const canReadInsurancePolicy = hasPermission('contract:salary_read') || hasPermission('payroll:read_all') || canManageEnrollment || canDeclareInsurance;
  const canReadAllowancePolicy = canReadInsurancePolicy || canPublishAllowance || canManagePolicy || hasPermission('policy:read');
  const canSeePolicies = canReadInsurancePolicy || canReadAllowancePolicy;
  const canPropose = hasPermission('contract:salary_propose');
  const canSeeSalaryTab = canReadSalary || canPropose || canReadEnrollment || canReadDeclarations;
  const canManageLeavePolicy = hasPermission('leave:policy_manage');
  const canBrowseEmployees = hasPermission('user:read') || hasPermission('user:read_core') || hasPermission('user:onboard');
  const canManageAnnualLeave = canManageLeavePolicy && canBrowseEmployees;
  const [insuranceRules, setInsuranceRules] = useState([]);
  const [roleOptions, setRoleOptions] = useState([]);
  const [selectedRoleKey, setSelectedRoleKey] = useState('ALL');
  const [rolePolicies, setRolePolicies] = useState([]);
  const [policiesCatalog, setPoliciesCatalog] = useState([]);
  const [salaryBenchmark, setSalaryBenchmark] = useState(null);
  const [branches, setBranches] = useState([]);
  const [branchId, setBranchId] = useState(null);
  const [branchWageRules, setBranchWageRules] = useState([]);
  const [employees, setEmployees] = useState([]);
  const [employeeGrants, setEmployeeGrants] = useState({});
  const [employeeId, setEmployeeId] = useState(() => location.state?.employee?.id || null);
  const [focusedEmployee, setFocusedEmployee] = useState(() =>
    location.state?.employee?.id ? location.state.employee : null
  );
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
  const [activeTab, setActiveTab] = useState(
    onboarding || location.state?.employee?.id || !canSeePolicies
      ? (canSeeSalaryTab ? 'salary' : 'annual_leave')
      : 'policies'
  );
  const salaryRequest = useRef(0);
  const enrollmentRequest = useRef(0);
  const declarationRequest = useRef(0);
  const [loading, setLoading] = useState(false);
  const [saving, setSaving] = useState(false);
  const [rolePolicyForm] = Form.useForm();
  const [salaryForm] = Form.useForm();
  const [enrollmentForm] = Form.useForm();
  const [declarationForm] = Form.useForm();
  const selectedSourcePolicyId = Form.useWatch('sourcePolicyId', rolePolicyForm);
  const salaryEffectiveDate = Form.useWatch('effectiveDate', salaryForm);
  const proposedBaseSalary = Form.useWatch('baseSalary', salaryForm);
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
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.compensation.loadInsuranceRulesFailed));
    }
  }, [canReadInsurancePolicy, message]);

  const loadRolePolicies = useCallback(async (roleKey = selectedRoleKey) => {
    if (!canReadAllowancePolicy) return;
    try {
      let params;
      if (roleKey && roleKey !== 'ALL') {
        const [roleId, roleLevel] = String(roleKey).split('|');
        params = { roleId: Number(roleId), roleLevel: Number(roleLevel) };
      }
      setRolePolicies(await compensationApi.getRolePolicies(params) || []);
    } catch (err) {
      setRolePolicies([]);
      message.error(getErrorMessage(err, UI_MESSAGES.compensation.loadRolePoliciesFailed));
    }
  }, [canReadAllowancePolicy, message, selectedRoleKey]);

  const loadSalaryDecisions = useCallback(async (id) => {
    const request = ++salaryRequest.current;
    setSalaryDecisions([]);
    if (!id || !(hasEmployeePermission(id, 'contract:salary_read') || hasEmployeePermission(id, 'salary:change_approve'))) { setSalaryLoading(false); return; }
    setSalaryLoading(true);
    try {
      const rows = await compensationApi.getSalaryDecisions(id);
      if (request === salaryRequest.current) setSalaryDecisions(rows || []);
    } catch (err) {
      if (request === salaryRequest.current) message.error(getErrorMessage(err, UI_MESSAGES.compensation.loadSalaryDecisionsFailed));
    } finally { if (request === salaryRequest.current) setSalaryLoading(false); }
  }, [hasEmployeePermission, message]);

  const loadBranchWageRules = useCallback(async (id) => {
    if (!id || !canReadInsurancePolicy) return;
    try {
      setBranchWageRules(await compensationApi.getBranchWageRules(id) || []);
    } catch (err) {
      setBranchWageRules([]);
      message.error(getErrorMessage(err, UI_MESSAGES.compensation.loadBranchWageRulesFailed));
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
    } catch (err) {
      if (request === enrollmentRequest.current) message.error(getErrorMessage(err, UI_MESSAGES.compensation.loadEnrollmentsFailed));
    } finally { if (request === enrollmentRequest.current) setEnrollmentLoading(false); }
  }, [hasEmployeePermission, message]);

  const loadDeclarations = useCallback(async (id, selectedMonth) => {
    const request = ++declarationRequest.current;
    setDeclarations([]);
    if (!id || !(hasEmployeePermission(id, 'contract:salary_read') || hasEmployeePermission(id, 'insurance:declaration_approve'))) return;
    try {
      const rows = await compensationApi.getInsuranceDeclarations(id, selectedMonth.year(), selectedMonth.month() + 1);
      if (request === declarationRequest.current) setDeclarations(rows || []);
    } catch (err) {
      if (request === declarationRequest.current) message.error(getErrorMessage(err, UI_MESSAGES.compensation.loadDeclarationsFailed));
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
    const nextEmployee = location.state?.employee?.id ? location.state.employee : null;
    if (nextEmployee) {
      setFocusedEmployee(nextEmployee);
      setEmployeeId(nextEmployee.id);
      if (canSeeSalaryTab) {
        setActiveTab('salary');
      }
    } else {
      setFocusedEmployee(null);
      setEmployeeId(null);
    }
  }, [location.key, location.state, canSeeSalaryTab]);

  useEffect(() => {
    setLoading(true);
    Promise.all([
      loadInsuranceRules(),
      (canReadAllowancePolicy ? compensationApi.getRoleOptions() : Promise.resolve([])).then((items) => {
        setRoleOptions(Array.isArray(items) ? items : []);
      }).catch(() => message.error('Không tải được danh sách vai trò hệ thống.')),
      (hasPermission('policy:read') ? policyApi.list() : Promise.resolve([])).then((items) => {
        setPoliciesCatalog(Array.isArray(items) ? items.filter((p) => p.active !== false) : []);
      }).catch(() => {}),
      (canReadInsurancePolicy ? organizationApi.getCatalog().then((catalog) => catalog.branches) : Promise.resolve([])).then((items) => {
        const activeBranches = (items || []).filter((item) => item.status === 'ACTIVE');
        setBranches(activeBranches);
        if (activeBranches.length) setBranchId(activeBranches[0].id);
      }).catch(() => message.error('Không tải được danh sách chi nhánh.')),
      loadEmployees(),
    ]).finally(() => setLoading(false));
  }, [loadInsuranceRules, loadEmployees, canReadInsurancePolicy, canReadAllowancePolicy, hasPermission, message]);

  useEffect(() => { loadRolePolicies(selectedRoleKey); }, [selectedRoleKey, loadRolePolicies]);
  useEffect(() => {
    if (!employeeId) {
      setSalaryBenchmark(null);
      return;
    }
    let active = true;
    compensationApi.resolveRolePolicy({
      userId: employeeId,
      asOf: salaryEffectiveDate ? salaryEffectiveDate.format('YYYY-MM-DD') : undefined,
    }).then((res) => {
      if (active) setSalaryBenchmark(res || null);
    }).catch(() => {
      if (active) setSalaryBenchmark(null);
    });
    return () => { active = false; };
  }, [employeeId, salaryEffectiveDate]);
  useEffect(() => { loadBranchWageRules(branchId); }, [branchId, loadBranchWageRules]);
  useEffect(() => { loadSalaryDecisions(employeeId); }, [employeeId, loadSalaryDecisions]);
  useEffect(() => { loadEnrollments(employeeId); }, [employeeId, loadEnrollments]);
  useEffect(() => { loadDeclarations(employeeId, declarationMonth); }, [employeeId, declarationMonth, loadDeclarations]);

  const saveRolePolicy = async (values) => {
    const [rId, rLevel] = String(values.roleKey || '').split('|');
    if (!rId) {
      message.error('Vui lòng chọn vai trò hệ thống.');
      return;
    }
    setSaving(true);
    try {
      await compensationApi.publishRolePolicy({
        roleId: Number(rId),
        roleLevel: Number(rLevel ?? 0),
        domain: values.domain || 'ALL',
        minBaseSalary: values.minBaseSalary != null ? Number(values.minBaseSalary) : null,
        referenceBaseSalary: values.referenceBaseSalary != null ? Number(values.referenceBaseSalary) : null,
        maxBaseSalary: values.maxBaseSalary != null ? Number(values.maxBaseSalary) : null,
        monthlyAllowance: values.monthlyAllowance != null ? Number(values.monthlyAllowance) : 0,
        effectiveFrom: values.effectiveFrom.format('YYYY-MM-DD'),
        decisionReference: values.decisionReference.trim(),
        sourcePolicyId: values.sourcePolicyId || null,
        notes: values.notes?.trim() || null,
        autoPublishPolicyDocument: !values.sourcePolicyId,
        policyVisibility: values.policyVisibility || 'PUBLIC',
      });
      rolePolicyForm.resetFields();
      await Promise.all([
        loadRolePolicies(selectedRoleKey),
        hasPermission('policy:read') ? policyApi.list().then((items) => setPoliciesCatalog(Array.isArray(items) ? items.filter((p) => p.active !== false) : [])).catch(() => {}) : Promise.resolve(),
      ]);
      message.success('Đã ban hành chính sách khung lương & phụ cấp mới và đồng bộ quy chế.');
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.compensation.publishRolePolicyFailed));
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
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.compensation.saveEnrollmentFailed));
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
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.compensation.declareInsuranceFailed));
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
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.compensation.proposeSalaryFailed));
    } finally { setSaving(false); }
  };

  const approveSalary = async (id) => {
    if (!selectedCanApproveSalary) return;
    setSaving(true);
    try {
      await compensationApi.approveSalary(id);
      await loadSalaryDecisions(employeeId);
      message.success('Đã phê duyệt quyết định lương.');
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.compensation.approveSalaryFailed));
    } finally { setSaving(false); }
  };

  const insuranceColumns = [
    { title: 'Hiệu lực', key: 'dates', render: (_, row) => `${date(row.effectiveFrom)} – ${date(row.effectiveTo)}` },
    { title: 'Người lao động', key: 'employee', render: (_, row) => <span>BHXH {percent(row.employeeSocialRate)} · BHYT {percent(row.employeeHealthRate)} · BHTN {percent(row.employeeUnemploymentRate)}</span> },
    { title: 'Doanh nghiệp', key: 'employer', render: (_, row) => <span>BHXH {percent(row.employerSocialRate)} · BHYT {percent(row.employerHealthRate)} · BHTN {percent(row.employerUnemploymentRate)}</span> },
    { title: 'Căn cứ pháp lý', dataIndex: 'legalReference', key: 'legalReference', render: (value) => <span title={value}>{value || 'Chưa xác định'}</span> },
  ];

  const rolePolicyColumns = [
    {
      title: 'Vai trò hệ thống',
      key: 'role',
      render: (_, row) => (
        <span className="font-medium text-slate-800">
          {row.roleName || row.roleCode || '—'}
          {Number(row.roleLevel) > 0 ? ` (Bậc ${row.roleLevel})` : ''}
        </span>
      ),
    },
    { title: 'Miền áp dụng', dataIndex: 'domain', key: 'domain', render: getAllowanceDomainLabel },
    { title: 'Hiệu lực', key: 'dates', render: (_, row) => `${date(row.effectiveFrom)} – ${date(row.effectiveTo)}` },
    {
      title: 'Khung lương tham khảo',
      key: 'salaryRange',
      render: (_, row) => {
        const hasSalary = row.minBaseSalary != null || row.referenceBaseSalary != null || row.maxBaseSalary != null;
        if (!hasSalary) return <span className="text-slate-400">Chưa quy định</span>;
        return (
          <div className="text-xs">
            <div>{money(row.minBaseSalary)} – {money(row.maxBaseSalary)}</div>
            <div className="text-indigo-700 font-medium">Chuẩn: {money(row.referenceBaseSalary)}</div>
          </div>
        );
      },
    },
    { title: 'Phụ cấp/tháng', dataIndex: 'monthlyAllowance', key: 'monthlyAllowance', render: money },
    {
      title: 'Quyết định & Quy chế',
      key: 'decision',
      render: (_, row) => (
        <div className="text-xs">
          <div className="font-medium text-slate-800" title={row.decisionReference}>{row.decisionReference || 'Chưa xác định'}</div>
          {row.sourcePolicyTitle && <div className="text-slate-500 max-w-52 truncate" title={row.sourcePolicyTitle}>{row.sourcePolicyTitle}</div>}
        </div>
      ),
    },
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
  const salaryBenchmarkOutsideRange = salaryBenchmark
    && proposedBaseSalary != null
    && salaryBenchmark.minBaseSalary != null
    && salaryBenchmark.maxBaseSalary != null
    && (Number(proposedBaseSalary) < Number(salaryBenchmark.minBaseSalary) || Number(proposedBaseSalary) > Number(salaryBenchmark.maxBaseSalary));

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
      <div>
        <h3 className="font-bold text-slate-800">Chính sách khung lương tham khảo &amp; phụ cấp theo Vai trò hệ thống</h3>
        <p className="text-xs text-slate-500">Ban hành khung lương cơ bản tham khảo (dùng khi tạo nhân sự &amp; đề xuất lương) và phụ cấp cố định hằng tháng theo vai trò + miền nhiệm vụ. Mọi thay đổi đều lưu phiên bản theo ngày hiệu lực và liên kết kho Quy chế cho AI Chatbot.</p>
      </div>
      <Select
        className="w-full md:w-80"
        placeholder="Lọc theo vai trò hệ thống"
        value={selectedRoleKey}
        onChange={setSelectedRoleKey}
        options={[
          { value: 'ALL', label: 'Tất cả vai trò hệ thống' },
          ...roleOptions.map((item) => ({ value: `${item.roleId}|${item.roleLevel}`, label: item.displayName })),
        ]}
      />
      <Table rowKey="id" columns={rolePolicyColumns} dataSource={rolePolicies} pagination={{ pageSize: 6 }} scroll={{ x: 960 }} size="small" />
      {canManageRolePolicy && <Form
        form={rolePolicyForm}
        layout="vertical"
        initialValues={{ domain: 'ALL', monthlyAllowance: 0, policyVisibility: 'PUBLIC' }}
        onFinish={saveRolePolicy}
        className="border-t border-slate-100 pt-4 space-y-3"
      >
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h4 className="font-semibold text-sm">Ban hành / Sửa đổi khung lương &amp; phụ cấp mới</h4>
        </div>
        <Alert
          type="info"
          showIcon
          message="Ban hành quy chế mới sẽ tự động chốt ngày kết thúc của phiên bản cũ, đồng bộ văn bản quy chế cho Chatbot và không làm thay đổi mức lương hợp đồng đã duyệt hoặc đã nhận của nhân viên cũ."
        />
        <div className="grid grid-cols-1 md:grid-cols-3 gap-x-4">
          <Form.Item name="roleKey" label="Vai trò hệ thống" rules={[{ required: true, message: 'Chọn vai trò hệ thống' }]}>
            <Select
              placeholder="Chọn vai trò"
              options={roleOptions.map((item) => ({ value: `${item.roleId}|${item.roleLevel}`, label: item.displayName }))}
            />
          </Form.Item>
          <Form.Item name="domain" label="Miền áp dụng" rules={[{ required: true, message: 'Chọn miền áp dụng' }]}>
            <Select options={ALLOWANCE_DOMAIN_OPTIONS} />
          </Form.Item>
          <Form.Item name="effectiveFrom" label="Ngày hiệu lực" rules={[{ required: true, message: 'Chọn ngày hiệu lực' }]}>
            <DatePicker className="w-full" format="DD/MM/YYYY" />
          </Form.Item>
          <Form.Item name="minBaseSalary" label="Lương tối thiểu tham khảo (đ)">
            <InputNumber className="w-full" min={0} precision={0} placeholder="Để trống nếu không giới hạn" />
          </Form.Item>
          <Form.Item name="referenceBaseSalary" label="Lương chuẩn tham khảo (đ)">
            <InputNumber className="w-full" min={0} precision={0} placeholder="VD: 12000000" />
          </Form.Item>
          <Form.Item name="maxBaseSalary" label="Lương tối đa tham khảo (đ)">
            <InputNumber className="w-full" min={0} precision={0} placeholder="Để trống nếu không giới hạn" />
          </Form.Item>
          <Form.Item name="monthlyAllowance" label="Phụ cấp cố định/tháng (đ)" rules={[{ required: true, message: 'Nhập mức phụ cấp' }]}>
            <InputNumber className="w-full" min={0} precision={0} />
          </Form.Item>
          <Form.Item name="decisionReference" label="Số quyết định / văn bản" rules={[{ required: true, whitespace: true, message: 'Nhập số quyết định' }]}>
            <Input placeholder="VD: QD-KL-2027-01" />
          </Form.Item>
          <Form.Item name="sourcePolicyId" label="Gắn Quy chế văn bản (Chatbot)">
            <Select
              allowClear
              showSearch
              optionFilterProp="label"
              placeholder="Để trống: tự tạo Quy chế mới"
              options={policiesCatalog.map((p) => ({ value: p.id, label: p.title }))}
            />
          </Form.Item>
          {!selectedSourcePolicyId && (
            <Form.Item name="policyVisibility" label="Phạm vi Quy chế tự tạo cho Chatbot">
              <Select options={[
                { value: 'PUBLIC', label: 'Công khai (mọi nhân viên hỏi được)' },
                { value: 'PRIVATE', label: 'Giới hạn người có quyền đọc lương' },
              ]} />
            </Form.Item>
          )}
          <Form.Item name="notes" label="Ghi chú chính sách" className={!selectedSourcePolicyId ? 'md:col-span-2' : 'md:col-span-3'}>
            <Input placeholder="Ghi chú ngắn gọn (không bắt buộc)" maxLength={500} />
          </Form.Item>
        </div>
        <Button type="primary" htmlType="submit" loading={saving}>Ban hành chính sách &amp; Đồng bộ quy chế</Button>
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
    {selectedCanPropose && <Form form={salaryForm} layout="vertical" onFinish={proposeSalary} className="border-t border-slate-100 pt-4 space-y-3">
      <h4 className="font-semibold text-sm">Đề xuất mức lương hợp đồng</h4>
      {salaryBenchmark && (
        <div className="rounded-xl border border-indigo-200 bg-indigo-50/50 p-3 text-xs space-y-1">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <span className="font-semibold text-indigo-900">
              Tham khảo theo vai trò: {salaryBenchmark.roleName || salaryBenchmark.roleCode || '—'}
              {Number(salaryBenchmark.roleLevel) > 0 ? ` (Bậc ${salaryBenchmark.roleLevel})` : ''} · {getAllowanceDomainLabel(salaryBenchmark.domain || 'ALL')}
            </span>
            {salaryBenchmark.referenceBaseSalary != null && (
              <Button size="small" onClick={() => salaryForm.setFieldValue('baseSalary', Number(salaryBenchmark.referenceBaseSalary))}>
                Điền mức chuẩn ({money(salaryBenchmark.referenceBaseSalary)})
              </Button>
            )}
          </div>
          <div className="text-slate-600 flex flex-wrap gap-x-4 gap-y-1">
            {salaryBenchmark.minBaseSalary != null && salaryBenchmark.maxBaseSalary != null ? (
              <span>Khung lương: <strong>{money(salaryBenchmark.minBaseSalary)} – {money(salaryBenchmark.maxBaseSalary)}</strong></span>
            ) : (
              <span>Chưa ban hành khung lương tham khảo cho vai trò này</span>
            )}
            {salaryBenchmark.monthlyAllowance != null && <span>Phụ cấp chính sách: <strong>{money(salaryBenchmark.monthlyAllowance)}</strong></span>}
            {salaryBenchmark.branchMinimumWage != null && <span>Sàn tối thiểu vùng: <strong>{money(salaryBenchmark.branchMinimumWage)}</strong></span>}
          </div>
          {(salaryBenchmark.decisionReference || salaryBenchmark.sourcePolicyTitle) && (
            <div className="text-[11px] text-slate-500">
              Căn cứ: {salaryBenchmark.decisionReference}{salaryBenchmark.sourcePolicyTitle ? ` — ${salaryBenchmark.sourcePolicyTitle}` : ''}
            </div>
          )}
        </div>
      )}
      {salaryBenchmarkOutsideRange && (
        <Alert
          type="warning"
          showIcon
          message={`Mức lương đang nhập nằm ngoài khung tham khảo (${money(salaryBenchmark.minBaseSalary)} – ${money(salaryBenchmark.maxBaseSalary)}); vẫn có thể trình phê duyệt theo thỏa thuận.`}
        />
      )}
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
        {needsSeparateReview ? (
          <Alert className="mb-3" type="warning" showIcon message="Trường hợp này cần thẩm định bảo hiểm riêng; chưa thể ghi nhận tự động tại đây." />
        ) : (
          <Button type="primary" htmlType="submit" loading={saving}>Lưu hồ sơ bảo hiểm</Button>
        )}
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

  const tabItems = [
    ...(canSeePolicies ? [{ key: 'policies', label: 'Chính sách lương, phụ cấp & bảo hiểm', children: policyTab }] : []),
    ...(canSeeSalaryTab ? [{ key: 'salary', label: 'Quyết định lương', children: salaryTab }] : []),
    ...(canManageAnnualLeave ? [{
      key: 'annual_leave',
      label: 'Quyền phép năm',
      children: (
        <AnnualEntitlementPanel
          focusedEmployee={focusedEmployee}
          onClearFocus={() => setFocusedEmployee(null)}
        />
      ),
    }] : []),
  ];
  const effectiveActiveTab = tabItems.some((item) => item.key === activeTab) ? activeTab : tabItems[0]?.key;

  return <div className="space-y-5 pb-12">
    <header className="bg-white border border-slate-200 rounded-2xl p-5"><h2 className="text-xl font-bold text-slate-800">Lương và chế độ nhân viên</h2><p className="text-sm text-slate-500 mt-1">Quản lý khung lương tham khảo và phụ cấp theo vai trò, quy định bảo hiểm, quyết định lương cá nhân và quyền phép năm.</p></header>
    {onboarding && <Alert
      type="info"
      showIcon
      message="Tài khoản đã được tạo; chế độ nhân viên cần được hoàn tất riêng"
      description={<div className="space-y-1 text-sm">
        <div>Quyết định lương: {!selectedCanReadSalary ? 'Cần quyền đọc lương trong phạm vi nhân viên để kiểm tra' : salaryLoading ? 'Đang kiểm tra' : hasEffectiveSalary ? 'Đã có mức hiệu lực' : hasFutureSalary ? 'Đã duyệt, chờ ngày hiệu lực' : hasPendingSalary ? 'Đang chờ phê duyệt' : 'Chưa có mức được duyệt. Nhân sự cần gửi đề xuất ở bên dưới.'}</div>
        <div>Tham gia bảo hiểm: {!selectedCanReadEnrollment ? 'Cần quyền đọc hồ sơ bảo hiểm trong phạm vi nhân viên để kiểm tra' : enrollmentLoading ? 'Đang kiểm tra' : hasEffectiveEnrollment ? 'Đã có hồ sơ hiệu lực' : hasFutureEnrollment ? 'Đã có hồ sơ chờ ngày hiệu lực' : 'Chưa có hồ sơ hiệu lực. Người có quyền cần xác định theo hợp đồng.'}</div>
      </div>}
    />}
    <Tabs activeKey={effectiveActiveTab} onChange={setActiveTab} items={tabItems} />
  </div>;
};
