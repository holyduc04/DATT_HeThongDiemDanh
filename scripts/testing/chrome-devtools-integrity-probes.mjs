import fs from 'node:fs';
import path from 'node:path';
import { evaluate, saveJson } from './chrome-devtools-audit.mjs';

const audit = JSON.parse(fs.readFileSync('docs/evidence/system-audit-20261103/results.json', 'utf8'));
const checks = [];
const page = key => audit.accounts.find(a=>a.key===key)?.pageId;
function record(check) {
  checks.push(check);
  saveJson('integrity-probes', { updatedAt:new Date().toISOString(), checks });
  console.log(JSON.stringify(check));
}
function fetchSummary(id, url, includeScope=false) {
  return evaluate(id, `async()=>{
    const ctrl=new AbortController();const timer=setTimeout(()=>ctrl.abort(),12000);
    let status,bytes=0;
    try {
      const r=await fetch(${JSON.stringify(url)},{headers:{Authorization:'Bearer '+localStorage.getItem('jwt_token')},signal:ctrl.signal});status=r.status;
      const reader=r.body.getReader();const decoder=new TextDecoder();let text='';
      while(true){const item=await reader.read();if(item.done)break;bytes+=item.value.byteLength;if(bytes>6*1024*1024){ctrl.abort();return{status,bytes,complete:false,reason:'response_exceeds_6MiB'};}text+=decoder.decode(item.value,{stream:true});}
      text+=decoder.decode();let body;try{body=JSON.parse(text);}catch(e){return{status,bytes,complete:true,validJson:false,reason:'invalid_json'};}
      const data=body?.data;const rows=Array.isArray(data)?data:(data?.content||[]);
      return{status,bytes,complete:true,validJson:true,message:body?.message,rowCount:rows.length,total:data?.totalElements,...(${includeScope}?{departmentIds:[...new Set(rows.map(x=>x.departmentId))]}:{})};
    }catch(e){return{status,bytes,complete:false,reason:e.name};}finally{clearTimeout(timer);}
  }`);
}
for (const item of [
  ['employee','/api/v1/schedules?startDate=2026-11-03&endDate=2026-11-03'],
  ['employee','/api/v1/schedules?startDate=2026-11-02&endDate=2026-11-08'],
  ['admin','/api/v1/admin/users/all'],
  ['executive','/api/v1/admin/users/all'],
  ['manager','/api/v1/leaves/all'],
  ['payroll','/api/v1/leaves/all'],
  ['executive','/api/v1/leaves/all'],
]) {
  const [account,url]=item;
  try{
    const actual=fetchSummary(page(account),url);
    record({name:'pending-response-integrity',account,url,status:actual.status===200&&actual.validJson&&actual.complete?'PASS':actual.reason==='response_exceeds_6MiB'?'BLOCKED':'FAIL',actual});
  }catch(error){record({name:'pending-response-integrity',account,url,status:'FAIL',actual:String(error.message).slice(0,500)});}
}
for(const departmentId of [5,11]){
  const url='/api/v1/admin/users?page=0&size=100&departmentId='+departmentId;
  const actual=fetchSummary(page('manager'),url,true);
  const expected=departmentId===5?'Only directly managed department 5':'No access to child department 11 without a tree grant';
  const pass=departmentId===5?actual.status===200&&actual.validJson&&actual.rowCount>0&&actual.departmentIds?.every(x=>x===5):[403,404].includes(actual.status)||(actual.status===200&&actual.validJson&&actual.rowCount===0);
  record({name:'department-data-scope',account:'manager',departmentId,expected,status:pass?'PASS':'FAIL',actual});
}
const actual=fetchSummary(page('admin'),'/api/v1/payroll/workflow/periods?month=10&year=2026');
record({name:'admin-payroll-api-denied',expected:'403',status:actual.status===403?'PASS':'FAIL',actual});
console.log('INTEGRITY SUMMARY '+JSON.stringify(checks.reduce((a,c)=>(a[c.status]=(a[c.status]||0)+1,a),{})));
