import sys
import subprocess
import requests

sys.stdout.reconfigure(encoding='utf-8')

cmd = ['docker', 'exec', '-i', 'attendance-db', 'mysql', '-uroot', '-p123456', 'attendance_sys', '-N', '-s', '-e', 'SELECT reset_token FROM users WHERE email = "madung1409@gmail.com";']
res = subprocess.run(cmd, capture_output=True, text=True)
token = res.stdout.strip()
print('Reset token from DB:', token)

r2 = requests.post('http://localhost:8080/api/v1/auth/reset-password', json={
    'token': token,
    'newPassword': 'Password123@',
    'confirmPassword': 'Password123@'
})
print('Reset-password status:', r2.status_code, r2.json())

r3 = requests.post('http://localhost:8080/api/v1/auth/login', json={'email': 'madung1409@gmail.com', 'password': 'Password123@'})
print('Login status:', r3.status_code)
if r3.status_code == 200:
    jwt = r3.json().get('data', {}).get('token')
    print('LOGIN SUCCESS! JWT Token length:', len(jwt))
    with open('ai-face-service/testbench/token_user4.txt', 'w', encoding='utf-8') as f:
        f.write(jwt)
else:
    print('Login error:', r3.text)
