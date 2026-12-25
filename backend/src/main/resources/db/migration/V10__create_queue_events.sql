CREATE TABLE queue_events (
    id BINARY(16) NOT NULL,
    queue_id BINARY(16) NOT NULL,
    action VARCHAR(40) NOT NULL,
    actor_id BINARY(16) NOT NULL,
    occurred_at DATETIME(6) NOT NULL,
    reason VARCHAR(280) NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_queue_events_queue FOREIGN KEY (queue_id)
        REFERENCES daily_queues (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_queue_events_actor FOREIGN KEY (actor_id)
        REFERENCES users (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    INDEX idx_queue_events_queue (queue_id, occurred_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
