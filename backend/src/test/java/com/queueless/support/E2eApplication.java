package com.queueless.support;

import com.queueless.QueueLessApplication;
import org.springframework.boot.SpringApplication;

import java.sql.DriverManager;
import java.util.ArrayList;
import java.util.List;

/**
 * Starts the real application for the browser tests on an emptied test schema.
 * Refuses any schema whose name does not end in "_test". Started by frontend/playwright.config.ts.
 */
public final class E2eApplication {

    private E2eApplication() {}

    public static void main(String[] args) throws Exception {
        String url = System.getenv("DB_URL");
        String schema = System.getenv("TEST_DB_SCHEMA");
        if (url == null) {
            throw new IllegalStateException("DB_URL is not set");
        }
        TestSchemaGuard.assertSafeTestSchema(schema, url);
        try (var connection = DriverManager.getConnection(url, System.getenv("DB_USERNAME"), System.getenv("DB_PASSWORD"));
             var statement = connection.createStatement()) {
            if (!schema.equals(connection.getCatalog())) {
                throw new IllegalStateException("Connected to an unexpected schema");
            }
            List<String> tables = new ArrayList<>();
            try (var rs = statement.executeQuery(
                    "SELECT table_name FROM information_schema.tables WHERE table_schema = DATABASE() "
                            + "AND table_type = 'BASE TABLE' AND table_name <> 'flyway_schema_history'")) {
                while (rs.next()) {
                    tables.add(rs.getString(1));
                }
            }
            statement.execute("SET FOREIGN_KEY_CHECKS = 0");
            for (String table : tables) {
                statement.execute("DELETE FROM `" + table + "`");
            }
        }
        SpringApplication.run(QueueLessApplication.class, args);
    }
}
