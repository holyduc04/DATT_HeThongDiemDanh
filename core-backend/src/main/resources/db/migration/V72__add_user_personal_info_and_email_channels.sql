-- V72: Add user personal information and email channels
ALTER TABLE users
    ADD COLUMN personal_email VARCHAR(150) NULL,
    ADD COLUMN phone_number VARCHAR(15) NULL,
    ADD COLUMN citizen_id VARCHAR(20) NULL,
    ADD COLUMN date_of_birth DATE NULL,
    ADD COLUMN gender VARCHAR(10) NULL,
    ADD CONSTRAINT uk_users_citizen_id UNIQUE (citizen_id);
