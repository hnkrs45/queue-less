CREATE TABLE staff_assignments (
    id BINARY(16) NOT NULL,
    user_id BINARY(16) NOT NULL,
    organization_id BINARY(16) NOT NULL,
    department_id BINARY(16) NULL,
    role VARCHAR(20) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT chk_staff_role CHECK (role IN ('ADMIN', 'OPERATOR')),
    CONSTRAINT fk_staff_user FOREIGN KEY (user_id)
        REFERENCES users (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_staff_org FOREIGN KEY (organization_id)
        REFERENCES organizations (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_staff_dept FOREIGN KEY (department_id)
        REFERENCES departments (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    INDEX idx_staff_user (user_id),
    INDEX idx_staff_dept (department_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
