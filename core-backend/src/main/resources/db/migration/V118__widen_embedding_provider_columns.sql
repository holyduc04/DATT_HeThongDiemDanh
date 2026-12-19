-- V110: Widen embedding_provider column to support local ONNX model identifiers
-- (e.g. local:sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2)
SET NAMES utf8mb4;

ALTER TABLE `policy_knowledge_chunks`
    MODIFY COLUMN `embedding_provider` VARCHAR(120) NOT NULL COMMENT 'Tên provider/model embedding (GEMINI, OPENAI, local:...)';

SET @has_exemplars := (
    SELECT COUNT(*)
    FROM information_schema.TABLES
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'chatbot_exemplars'
);
SET @sql_exemplars := IF(
    @has_exemplars > 0,
    'ALTER TABLE `chatbot_exemplars` MODIFY COLUMN `embedding_provider` VARCHAR(120) NOT NULL',
    'SELECT 1'
);
PREPARE stmt_ex FROM @sql_exemplars;
EXECUTE stmt_ex;
DEALLOCATE PREPARE stmt_ex;
