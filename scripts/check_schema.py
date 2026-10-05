import pymysql

conn = pymysql.connect(host='localhost', user='root', password='123456', database='attendance_sys')
cur = conn.cursor()

cur.execute("SHOW TABLES LIKE 'departments'")
print("departments table:", cur.fetchone())

cur.execute("DESCRIBE branches")
print("branches columns:", [r[0] for r in cur.fetchall()])

cur.execute("DESCRIBE users")
print("users columns:", [r[0] for r in cur.fetchall()])

cur.execute("SELECT id, branch_code, branch_name FROM branches")
print("branches data:", cur.fetchall())

conn.close()
