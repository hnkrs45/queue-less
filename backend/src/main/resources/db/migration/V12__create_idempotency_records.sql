CREATE TABLE idempotency_records (
    id BINARY(16) NOT NULL,
    actor_id BINARY(16) NOT NULL,
    route VARCHAR(120) NOT NULL,
    idem_key VARCHAR(128) NOT NULL,
    payload_hash CHAR(64) NOT NULL,
    response_status INT NOT NULL,
    response_body TEXT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_idempotency_actor_route_key (actor_id, route, idem_key),
    CONSTRAINT fk_idempotency_actor FOREIGN KEY (actor_id)
        REFERENCES users (id) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
