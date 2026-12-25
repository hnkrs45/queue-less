CREATE TABLE tickets (
    id BINARY(16) NOT NULL,
    queue_id BINARY(16) NOT NULL,
    owner_id BINARY(16) NOT NULL,
    number INT NOT NULL,
    code VARCHAR(24) NOT NULL,
    status VARCHAR(20) NOT NULL,
    entered_at DATETIME(6) NOT NULL,
    counter_id BINARY(16) NULL,
    called_at DATETIME(6) NULL,
    started_at DATETIME(6) NULL,
    ended_at DATETIME(6) NULL,
    recall_count INT NOT NULL DEFAULT 0,
    active_counter_id BINARY(16) GENERATED ALWAYS AS (
        CASE WHEN status IN ('CALLED', 'IN_SERVICE') THEN counter_id ELSE NULL END
    ) STORED,
    active_owner_id BINARY(16) GENERATED ALWAYS AS (
        CASE WHEN status IN ('WAITING', 'CALLED', 'IN_SERVICE') THEN owner_id ELSE NULL END
    ) STORED,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_tickets_queue_number (queue_id, number),
    UNIQUE KEY uq_tickets_active_counter (active_counter_id),
    UNIQUE KEY uq_tickets_active_owner_queue (queue_id, active_owner_id),
    INDEX idx_tickets_queue_status_order (queue_id, status, entered_at, number),
    INDEX idx_tickets_owner (owner_id, created_at),
    CONSTRAINT chk_ticket_status CHECK (status IN ('WAITING', 'CALLED', 'IN_SERVICE', 'COMPLETED', 'MISSED', 'CANCELLED')),
    CONSTRAINT fk_tickets_queue FOREIGN KEY (queue_id)
        REFERENCES daily_queues (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_tickets_owner FOREIGN KEY (owner_id)
        REFERENCES users (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_tickets_counter FOREIGN KEY (counter_id)
        REFERENCES counters (id) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
