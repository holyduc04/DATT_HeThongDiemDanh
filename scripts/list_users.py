import os
import urllib.request
import json

req = urllib.request.Request('http://localhost:8080/api/v1/auth/login', data=json.dumps({'email':'admin@congty.com','password':os.environ["ATTENDANCE_AUDIT_PASSWORD"]}).encode(), headers={'Content-Type':'application/json'})
res = urllib.request.urlopen(req)
token = json.loads(res.read())['data']['token']

req2 = urllib.request.Request('http://localhost:8080/api/v1/admin/users/all', headers={'Authorization': f'Bearer {token}'})
res2 = urllib.request.urlopen(req2)
users = json.loads(res2.read())['data']
for u in users:
    print(f"ID: {u.get('id')} | Email: {u.get('email')} | Role: {u.get('role')} | Job: {u.get('jobTitle')}")
