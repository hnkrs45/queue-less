package com.queueless.support;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TestSchemaGuardTest {

    @Test
    void acceptsSchemasEndingInUnderscoreTest() {
        assertDoesNotThrow(() -> TestSchemaGuard.assertSafeTestSchema(
                "queueless_test", "jdbc:mysql://127.0.0.1:3306/queueless_test?connectionTimeZone=UTC"));
    }

    @Test
    void rejectsNonTestSchema() {
        assertThrows(IllegalStateException.class, () -> TestSchemaGuard.assertSafeTestSchema(
                "queueless", "jdbc:mysql://127.0.0.1:3306/queueless"));
        assertThrows(IllegalStateException.class, () -> TestSchemaGuard.assertSafeTestSchema(
                "production", "jdbc:mysql://127.0.0.1:3306/production"));
        assertThrows(IllegalStateException.class, () -> TestSchemaGuard.assertSafeTestSchema(
                "", "jdbc:mysql://127.0.0.1:3306/queueless_test"));
    }

    @Test
    void rejectsMismatchedJdbcUrl() {
        assertThrows(IllegalStateException.class, () -> TestSchemaGuard.assertSafeTestSchema(
                "queueless_test", "jdbc:mysql://127.0.0.1:3306/queueless"));
    }
}
