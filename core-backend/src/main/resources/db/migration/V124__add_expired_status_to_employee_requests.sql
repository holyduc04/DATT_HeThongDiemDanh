-- Add EXPIRED status to employee_requests for auto-expired shift changes, overtime, and attended pending leaves
ALTER TABLE employee_requests
    MODIFY COLUMN status ENUM('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED', 'EXPIRED') NOT NULL DEFAULT 'PENDING';
