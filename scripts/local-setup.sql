-- QueueLess local MySQL setup script.
-- Run as MySQL root:
--   /usr/local/mysql-26.7.0-macos15-arm64/bin/mysql -u root -p < scripts/local-setup.sql
--
-- Creates two isolated schemas (utf8mb4 / InnoDB) and a dedicated app user.
-- Replace 'CHANGE_ME_LOCAL_ONLY' with your chosen local password before running,
-- and set DB_PASSWORD / TEST_DB_PASSWORD in your shell environment (never commit real passwords).

CREATE DATABASE IF NOT EXISTS `queueless`
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;

CREATE DATABASE IF NOT EXISTS `queueless_test`
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;

CREATE USER IF NOT EXISTS 'queueless_app'@'localhost' IDENTIFIED BY 'CHANGE_ME_LOCAL_ONLY';
CREATE USER IF NOT EXISTS 'queueless_app'@'127.0.0.1' IDENTIFIED BY 'CHANGE_ME_LOCAL_ONLY';

GRANT ALL PRIVILEGES ON `queueless`.* TO 'queueless_app'@'localhost';
GRANT ALL PRIVILEGES ON `queueless`.* TO 'queueless_app'@'127.0.0.1';

GRANT ALL PRIVILEGES ON `queueless_test`.* TO 'queueless_app'@'localhost';
GRANT ALL PRIVILEGES ON `queueless_test`.* TO 'queueless_app'@'127.0.0.1';

FLUSH PRIVILEGES;
