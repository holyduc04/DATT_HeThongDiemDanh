import fs from 'node:fs';
import path from 'node:path';
import { call, evaluate, settle, saveJson } from './chrome-devtools-audit.mjs';

// Recheck exact CSS viewport; resizing the browser window may be clamped by Chrome.
const audit = JSON.parse(fs.readFileSync('docs/evidence/system-audit-20261103/results.json', 'utf8'));
const checks = [];
for (const original of audit.checks.filter(c => c.category === 'mobile-layout')) {
  const id = audit.accounts.find(a => a.key === original.account).pageId;
  try {
    call('navigate_page', id, '--url', audit.origin + original.actual.path);
    call('emulate', id, '--viewport', '390x844x1,mobile,touch');
    const state = settle(id);
    const viewport = evaluate(id, '()=>({width:innerWidth,height:innerHeight,documentWidth:document.documentElement.scrollWidth})');
    call('take_screenshot', id, '--filePath', path.resolve(`docs/evidence/system-audit-20261103/${original.account}-mobile-exact.png`), '--fullPage');
    checks.push({ category:'mobile-layout', account:original.account, status:viewport.width===390&&viewport.height===844&&!state.horizontalOverflow?'PASS':'FAIL', actual:{path:state.path,viewport,horizontalOverflow:state.horizontalOverflow} });
  } catch (error) {
    checks.push({category:'mobile-layout',account:original.account,status:'FAIL',actual:String(error.message).slice(0,500)});
  } finally {
    call('emulate', id);
  }
  saveJson('mobile-exact-probes', {updatedAt:new Date().toISOString(),supersedes:'mobile-layout measurements in results.json',checks});
  console.log(JSON.stringify(checks.at(-1)));
}
