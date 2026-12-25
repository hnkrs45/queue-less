package com.queueless.support;

/**
 * Safety guard required by AGENTS.md section 2:
 * Database tests MUST refuse to run if the target schema name does not end in "_test".
 */
public final class TestSchemaGuard {

    private TestSchemaGuard() {}

    public static void assertSafeTestSchema(String schemaName, String jdbcUrl) {
        if (schemaName == null || !schemaName.endsWith("_test")) {
            throw new IllegalStateException(
                    "Refusing to run database tests: TEST_DB_SCHEMA must end in '_test', got: " + schemaName);
        }
        if (jdbcUrl != null && !jdbcUrl.contains("/" + schemaName)) {
            throw new IllegalStateException(
                    "Refusing to run database tests: JDBC URL does not target schema '" + schemaName + "'.");
        }
    }
}
