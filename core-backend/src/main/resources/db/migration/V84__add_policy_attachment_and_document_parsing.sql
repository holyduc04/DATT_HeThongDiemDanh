-- V84: Add attachment fields to policies table for PDF and Word documents
SET NAMES utf8mb4;

ALTER TABLE `policies`
    ADD COLUMN `attachment_url` VARCHAR(500) NULL AFTER `content`,
    ADD COLUMN `attachment_name` VARCHAR(255) NULL AFTER `attachment_url`,
    ADD COLUMN `file_type` VARCHAR(50) NULL AFTER `attachment_name`;
