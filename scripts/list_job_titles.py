import os
import urllib.request
import json
import sys

sys.stdout.reconfigure(encoding='utf-8')

req = urllib.request.Request('http://localhost:8080/api/v1/auth/login', data=json.dumps({'email':'admin@congty.com','password':os.environ["ATTENDANCE_AUDIT_PASSWORD"]}).encode(), headers={'Content-Type':'application/json'})
res = urllib.request.urlopen(req)
token = json.loads(res.read())['data']['token']

req2 = urllib.request.Request('http://localhost:8080/api/v1/job-titles', headers={'Authorization': f'Bearer {token}'})
res2 = urllib.request.urlopen(req2)
job_titles = json.loads(res2.read())['data']
for jt in job_titles:
    print(f"ID: {jt.get('id')} | Code: {jt.get('titleCode')} | Name: {jt.get('titleName')} | Role: {jt.get('defaultRole')}")
