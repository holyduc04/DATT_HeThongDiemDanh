import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { Building2, Network, RefreshCw } from 'lucide-react';
import { organizationApi } from '../../api/organizationApi';

const keyOf = (value) => value == null ? null : String(value);
const byName = (field) => (left, right) => (left[field] || '').localeCompare(right[field] || '', 'vi');

// Keep disconnected and cyclic records visible without allowing a malformed hierarchy to recurse forever.
const makeForest = (items, parentOf, nameField) => {
  const byId = new Map(items.map((item) => [keyOf(item.id), item]));
  const children = new Map();
  const roots = [];
  items.forEach((item) => {
    const id = keyOf(item.id);
    const parent = keyOf(parentOf(item));
    if (parent && parent !== id && byId.has(parent)) {
      if (!children.has(parent)) children.set(parent, []);
      children.get(parent).push(item);
    } else {
      roots.push(item);
    }
  });

  const visited = new Set();
  const build = (item) => {
    const id = keyOf(item.id);
    if (visited.has(id)) return null;
    visited.add(id);
    return { item, children: (children.get(id) || []).sort(byName(nameField)).map(build).filter(Boolean) };
  };
  const forest = roots.sort(byName(nameField)).map(build).filter(Boolean);
  items.filter((item) => !visited.has(keyOf(item.id))).sort(byName(nameField)).forEach((item) => {
    const node = build(item);
    if (node) forest.push(node);
  });
  return forest;
};

const DepartmentList = ({ nodes }) => nodes.length > 0 && (
  <ul className="mt-3 space-y-2 border-l-2 border-slate-200 pl-4">
    {nodes.map(({ item, children }) => (
      <li key={item.id} className="min-w-0">
        <div className="flex min-w-0 items-start gap-2 rounded-lg bg-slate-50 px-3 py-2 text-slate-800">
          <Network aria-hidden="true" size={17} className="mt-0.5 shrink-0 text-indigo-600" />
          <span className="min-w-0 break-words" title={item.departmentName}>{item.departmentName || 'Phòng ban chưa có tên'}</span>
        </div>
        <DepartmentList nodes={children} />
      </li>
    ))}
  </ul>
);

const BranchList = ({ nodes, departmentsByBranch }) => nodes.length > 0 && (
  <ul className="space-y-4">
    {nodes.map(({ item, children }) => (
      <li key={item.id} className="min-w-0 rounded-xl border border-slate-200 bg-white p-4 shadow-xs sm:p-5">
        <div className="flex min-w-0 items-start gap-3">
          <Building2 aria-hidden="true" size={21} className="mt-0.5 shrink-0 text-indigo-600" />
          <h3 className="min-w-0 break-words text-base font-semibold text-slate-900" title={item.branchName}>{item.branchName || 'Chi nhánh chưa có tên'}</h3>
        </div>
        {departmentsByBranch.get(keyOf(item.id))?.length > 0 ? (
          <div className="mt-4 pl-1 sm:pl-8">
            <p className="text-sm font-medium text-slate-600">Phòng ban</p>
            <DepartmentList nodes={departmentsByBranch.get(keyOf(item.id))} />
          </div>
        ) : <p className="mt-3 pl-1 text-sm text-slate-500 sm:pl-8">Chưa có phòng ban.</p>}
        {children.length > 0 && <div className="mt-4 border-l-2 border-indigo-100 pl-4 sm:ml-8"><BranchList nodes={children} departmentsByBranch={departmentsByBranch} /></div>}
      </li>
    ))}
  </ul>
);

export const OrganizationCatalog = () => {
  const [catalog, setCatalog] = useState({ branches: [], departments: [] });
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(false);

  const loadCatalog = useCallback(async () => {
    setLoading(true);
    setError(false);
    try {
      const data = await organizationApi.getCatalog();
      setCatalog({
        branches: Array.isArray(data?.branches) ? data.branches : [],
        departments: Array.isArray(data?.departments) ? data.departments : [],
      });
    } catch {
      setCatalog({ branches: [], departments: [] });
      setError(true);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { loadCatalog(); }, [loadCatalog]);

  const { branches, departmentsByBranch, unassigned } = useMemo(() => {
    const branchIds = new Set(catalog.branches.map((branch) => keyOf(branch.id)));
    const grouped = new Map();
    const other = [];
    catalog.departments.forEach((department) => {
      const branchId = keyOf(department.branchId);
      if (!branchId || !branchIds.has(branchId)) {
        other.push(department);
      } else {
        if (!grouped.has(branchId)) grouped.set(branchId, []);
        grouped.get(branchId).push(department);
      }
    });
    return {
      branches: makeForest(catalog.branches, (branch) => branch.parentId, 'branchName'),
      departmentsByBranch: new Map([...grouped].map(([id, items]) => [id, makeForest(items, (department) => department.parentId, 'departmentName')])),
      unassigned: makeForest(other, (department) => department.parentId, 'departmentName'),
    };
  }, [catalog]);

  return (
    <div className="space-y-5 pb-12">
      <header className="rounded-2xl border border-slate-200 bg-white p-5 shadow-xs">
        <h2 className="flex items-center gap-2 text-xl font-bold text-slate-800"><Building2 aria-hidden="true" size={22} className="text-indigo-600" /> Danh mục tổ chức</h2>
        <p className="mt-1 text-sm text-slate-600">Xem chi nhánh và phòng ban theo cơ cấu tổ chức.</p>
      </header>
      {loading ? <p role="status" className="text-slate-700">Đang tải danh mục tổ chức...</p> : error ? (
        <div role="alert" className="rounded-xl border border-red-200 bg-red-50 p-4 text-red-800">
          <p>Không thể tải danh mục tổ chức.</p>
          <button type="button" onClick={loadCatalog} className="mt-2 inline-flex items-center gap-2 rounded-md px-2 py-1 underline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-red-700">
            <RefreshCw aria-hidden="true" size={16} /> Thử lại
          </button>
        </div>
      ) : branches.length === 0 && unassigned.length === 0 ? (
        <p className="rounded-xl border border-slate-200 bg-white p-5 text-slate-700">Chưa có chi nhánh hoặc phòng ban nào.</p>
      ) : (
        <section aria-label="Cơ cấu tổ chức" className="space-y-5">
          <BranchList nodes={branches} departmentsByBranch={departmentsByBranch} />
          {unassigned.length > 0 && (
            <div className="rounded-xl border border-slate-200 bg-white p-4 sm:p-5">
              <h3 className="font-semibold text-slate-900">Phòng ban chưa gắn với chi nhánh</h3>
              <DepartmentList nodes={unassigned} />
            </div>
          )}
        </section>
      )}
    </div>
  );
};
