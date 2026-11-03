import os
import sys
import pymysql
import bcrypt
from datetime import datetime

sys.stdout.reconfigure(encoding='utf-8')

def main():
    print("=== STARTING DATABASE RESET ===")
    
    # Generate BCrypt hash for configured demo password
    raw_password = os.environ["ATTENDANCE_AUDIT_PASSWORD"]
    hashed = bcrypt.hashpw(raw_password.encode('utf-8'), bcrypt.gensalt(10, prefix=b'2a')).decode('utf-8')
    print("Generated BCrypt hash for the configured password.")
    assert bcrypt.checkpw(raw_password.encode('utf-8'), hashed.encode('utf-8')), "BCrypt verification failed!"
    print("BCrypt hash verified successfully.")

    conn = pymysql.connect(
        host='localhost',
        user='root',
        password='123456',
        database='attendance_sys',
        charset='utf8mb4',
        autocommit=False
    )

    try:
        with conn.cursor() as cur:
            # 1. Disable FK checks
            print("Disabling foreign key checks...")
            cur.execute("SET FOREIGN_KEY_CHECKS = 0;")

            # 2. Reset manager_id in branches
            print("Clearing manager_id in branches...")
            cur.execute("UPDATE branches SET manager_id = NULL;")

            # 3. Truncate transactional tables
            tables_to_truncate = [
                'attendances',
                'attendance_corrections',
                'audit_logs',
                'business_trip_requests',
                'leave_requests',
                'shift_change_requests',
                'payroll_adjustments',
                'payroll_snapshots',
                'payroll_periods',
                'user_shift_schedules'
            ]
            for tbl in tables_to_truncate:
                print(f"Truncating {tbl}...")
                cur.execute(f"TRUNCATE TABLE {tbl};")

            # 4. Clean users table: remove non-admin users
            print("Removing non-admin users...")
            cur.execute("DELETE FROM users WHERE email != 'admin@congty.com';")
            deleted_count = cur.rowcount
            print(f"Deleted {deleted_count} non-admin user records.")

            # 5. Check if admin exists; update or insert
            cur.execute("SELECT id FROM users WHERE email = 'admin@congty.com';")
            admin_row = cur.fetchone()

            if admin_row:
                print(f"Updating admin@congty.com (id={admin_row[0]})...")
                cur.execute("""
                    UPDATE users 
                    SET password = %s,
                        must_change_password = 0,
                        password_updated_at = %s,
                        avatar_path = NULL,
                        face_encoding = NULL,
                        leave_balance = 12,
                        role = 'ROLE_ADMIN',
                        status = 'ACTIVE',
                        branch_id = 1,
                        shift_id = NULL,
                        reset_token = NULL,
                        reset_token_expiry = NULL
                    WHERE email = 'admin@congty.com';
                """, (hashed, datetime.now()))
            else:
                print("Admin user does not exist. Creating admin@congty.com...")
                cur.execute("""
                    INSERT INTO users (
                        email, password, full_name, role, status, 
                        branch_id, leave_balance, must_change_password, 
                        password_updated_at, department
                    ) VALUES (
                        'admin@congty.com', %s, 'Quản Trị Viên (Hệ Thống)', 'ROLE_ADMIN', 'ACTIVE',
                        1, 12, 0,
                        %s, 'Ban Quản Trị'
                    );
                """, (hashed, datetime.now()))

            # 6. Re-enable FK checks
            print("Re-enabling foreign key checks...")
            cur.execute("SET FOREIGN_KEY_CHECKS = 1;")

            conn.commit()
            print("Commit successful!")

        # 7. Verification phase
        print("\n=== VERIFICATION ===")
        with conn.cursor() as cur:
            all_tables = [
                'users', 'branches', 'shifts', 'attendances',
                'attendance_corrections', 'audit_logs', 'business_trip_requests',
                'leave_requests', 'shift_change_requests', 'payroll_adjustments',
                'payroll_snapshots', 'payroll_periods', 'user_shift_schedules'
            ]
            print("\nTable Row Counts:")
            for tbl in all_tables:
                cur.execute(f"SELECT COUNT(*) FROM {tbl};")
                cnt = cur.fetchone()[0]
                print(f"  - {tbl}: {cnt} rows")

            print("\nUsers Table Content:")
            cur.execute("SELECT id, email, full_name, role, status, must_change_password, branch_id, password FROM users;")
            for u in cur.fetchall():
                pwd_hash = u[7]
                is_valid = bcrypt.checkpw(raw_password.encode('utf-8'), pwd_hash.encode('utf-8'))
                print(f"  ID: {u[0]}, Email: {u[1]}, Name: {u[2]}, Role: {u[3]}, Status: {u[4]}, MustChangePwd: {u[5]}, BranchId: {u[6]}")
                print(f"  Password Hash: {pwd_hash}")
                print(f"  Configured password match: {is_valid}")

            print("\nBranches Table Content:")
            cur.execute("SELECT id, branch_code, branch_name, manager_id FROM branches;")
            for b in cur.fetchall():
                print(f"  ID: {b[0]}, Code: {b[1]}, Name: {b[2]}, ManagerID: {b[3]}")

    except Exception as e:
        conn.rollback()
        print(f"ERROR: {e}")
        raise e
    finally:
        conn.close()

if __name__ == '__main__':
    main()
