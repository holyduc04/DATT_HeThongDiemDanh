-- Keep the database column comment aligned with the ArcFace-only enrollment contract.
ALTER TABLE users
    MODIFY COLUMN face_encoding TEXT NULL COMMENT 'Vector ArcFace 512 chieu dang JSON';
