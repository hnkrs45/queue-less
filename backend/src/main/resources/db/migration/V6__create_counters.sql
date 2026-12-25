CREATE TABLE counters (
    id BINARY(16) NOT NULL,
    service_id BINARY(16) NOT NULL,
    name VARCHAR(80) NOT NULL,
    is_open BOOLEAN NOT NULL DEFAULT FALSE,
    current_operator_id BINARY(16) NULL,
    open_operator_id BINARY(16) GENERATED ALWAYS AS (
        CASE WHEN is_open = 1 THEN current_operator_id ELSE NULL END
    ) STORED,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_counters_open_operator (open_operator_id),
    CONSTRAINT fk_counters_service FOREIGN KEY (service_id)
        REFERENCES services (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_counters_operator FOREIGN KEY (current_operator_id)
        REFERENCES users (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    INDEX idx_counters_service (service_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
