CREATE TABLE alert_settings (
    user_id BINARY(16) NOT NULL,
    email_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    email_verified_at DATETIME(6) NULL,
    code_hash CHAR(64) NULL,
    code_expires_at DATETIME(6) NULL,
    code_attempts INT NOT NULL DEFAULT 0,
    code_sent_at DATETIME(6) NULL,
    codes_sent_on DATE NULL,
    codes_sent_count INT NOT NULL DEFAULT 0,
    PRIMARY KEY (user_id),
    CONSTRAINT fk_alert_settings_user FOREIGN KEY (user_id)
        REFERENCES users (id) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
