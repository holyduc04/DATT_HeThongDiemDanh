// Kiểm tra tĩnh hồ sơ; không chứng minh runtime hoặc cú pháp Mermaid đã render.
import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';
import { fileURLToPath } from 'node:url';

const dir = path.dirname(fileURLToPath(import.meta.url));
const root = path.dirname(dir);
const errors = [];
const matrix = fs.readFileSync(path.join(root, 'docs/presentation/rbac-presentation-matrix.md'), 'utf8');
const hash = crypto.createHash('sha256').update(matrix).digest('hex');
// Snapshot matrix V11.1: sáu vai trò nghiệp vụ, không có quyền quản trị nền tảng.
const expected = '2570be4accd7a35e851bea9680de64189b65f246c6fbfcd5d03033adee8b2399';
if (hash !== expected) errors.push('Matrix đã đổi: cần đối chiếu lại snapshot thiết kế.');
const permissions = new Set();
for (const line of matrix.split(/\r?\n/)) {
  if (!line.startsWith('|')) continue;
  const cells = line.split('|');
  const match = cells[2]?.match(/`([a-z_]+:[a-z_]+)`/);
  if (match) permissions.add(match[1]);
}
const trace = fs.readFileSync(path.join(dir, 'permission-traceability.md'), 'utf8');
const traced = [...trace.matchAll(/^\| `([a-z_]+:[a-z_]+)` \|/gm)].map(m => m[1]);
if (permissions.size !== 69) errors.push(`Không tìm thấy đúng 69 permission matrix: ${permissions.size}`);
for (const code of permissions) if (!traced.includes(code)) errors.push(`Thiếu mapping ${code}`);
for (const code of traced) if (!permissions.has(code)) errors.push(`Permission ngoài matrix ${code}`);
if (new Set(traced).size !== traced.length) errors.push('Trace có permission trùng.');
let links = 0;
let diagrams = 0;
const files = fs.readdirSync(dir).filter(n => n.endsWith('.md'));
for (const name of files) {
  const content = fs.readFileSync(path.join(dir, name), 'utf8');
  const fences = content.match(/^```/gm) || [];
  if (fences.length % 2) errors.push(`${name}: code fence chưa đóng`);
  diagrams += (content.match(/^```mermaid/gm) || []).length;
  for (const [, target] of content.matchAll(/\[[^\]]*\]\(([^)]+)\)/g)) {
    if (/^(https?:|#)/.test(target)) continue;
    const relative = target.split('#')[0].replace(/:\d+$/, '');
    if (!fs.existsSync(path.resolve(dir, relative))) errors.push(`${name}: link không tồn tại ${target}`);
    links++;
  }
  if (/ +$/m.test(content)) errors.push(`${name}: trailing spaces`);
}
const diagramDir = path.join(dir, 'diagrams');
const expectedDiagrams = [
  'usecase-01-employee-self-service',
  'usecase-02-workforce-and-organization',
  'usecase-03-scheduling-and-approvals',
  'usecase-04-timesheet-payroll-payment',
  'usecase-05-governance-and-platform',
  'sq-01-attendance', 'sq-02-leave-and-delegation', 'sq-03-shift-swap',
  'sq-04-timesheet-payroll', 'sq-05-disbursement', 'sq-06-authority-and-platform',
  'comm-01-attendance', 'comm-02-shift-swap', 'comm-03-timesheet-payroll',
  'comm-04-disbursement', 'comm-05-authority',
];
if (!fs.existsSync(path.join(diagramDir, 'style.puml'))) errors.push('Thiếu style PlantUML dùng chung.');
for (const diagram of expectedDiagrams) {
  const source = path.join(diagramDir, `${diagram}.puml`);
  const svg = path.join(diagramDir, 'svg', `${diagram}.svg`);
  if (!fs.existsSync(source)) errors.push(`Thiếu nguồn sơ đồ ${diagram}.puml`);
  else {
    const content = fs.readFileSync(source, 'utf8');
    if (!content.includes('@startuml') || !content.includes('@enduml')) errors.push(`${diagram}.puml: thiếu wrapper PlantUML`);
  }
  if (!fs.existsSync(svg)) errors.push(`Thiếu SVG render ${diagram}.svg`);
}
if (errors.length) {
  console.error(errors.join('\n'));
  process.exitCode = 1;
} else {
  console.log(`PASS: ${files.length} Markdown; ${permissions.size} permissions; ${links} local links; ${diagrams} Mermaid blocks (chưa render); ${expectedDiagrams.length} PlantUML sources/SVG; matrix hash khớp.`);
}
