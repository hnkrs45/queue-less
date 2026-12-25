CREATE TABLE daily_queues (
    id BINARY(16) NOT NULL,
    service_id BINARY(16) NOT NULL,
    local_date DATE NOT NULL,
    status VARCHAR(20) NOT NULL,
    pause_reason VARCHAR(280) NULL,
    next_number INT NOT NULL DEFAULT 1,
    revision BIGINT NOT NULL DEFAULT 0,
    opening_time TIME NOT NULL,
    closing_time TIME NOT NULL,
    daily_capacity INT NOT NULL,
    grace_seconds INT NOT NULL,
    default_service_minutes INT NOT NULL,
    opened_at DATETIME(6) NOT NULL,
    finalized_at DATETIME(6) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_daily_queues_service_date (service_id, local_date),
    CONSTRAINT chk_daily_queue_status CHECK (status IN ('OPEN', 'PAUSED', 'CLOSED', 'FINALIZED')),
    CONSTRAINT fk_daily_queues_service FOREIGN KEY (service_id)
        REFERENCES services (id) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
