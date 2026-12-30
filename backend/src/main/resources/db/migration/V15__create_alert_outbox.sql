CREATE TABLE alert_outbox (
    id BINARY(16) NOT NULL,
    ticket_id BINARY(16) NOT NULL,
    user_id BINARY(16) NOT NULL,
    channel VARCHAR(10) NOT NULL,
    kind VARCHAR(20) NOT NULL,
    entered_at DATETIME(6) NOT NULL,
    title VARCHAR(120) NOT NULL,
    body VARCHAR(500) NOT NULL,
    status VARCHAR(10) NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    next_attempt_at DATETIME(6) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    finished_at DATETIME(6) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_alert_outbox_once_per_entry (ticket_id, kind, entered_at, channel),
    INDEX idx_alert_outbox_pending (status, next_attempt_at),
    CONSTRAINT fk_alert_outbox_ticket FOREIGN KEY (ticket_id)
        REFERENCES tickets (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_alert_outbox_user FOREIGN KEY (user_id)
        REFERENCES users (id) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
