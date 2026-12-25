package com.queueless.ticketing.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.SQLException;
import java.util.function.Supplier;

/**
 * Runs mutating queue transactions at READ COMMITTED and retries the ENTIRE
 * transaction up to 3 times on MySQL deadlock (1213) or lock wait timeout (1205).
 */
@Component
public class TransactionRetryExecutor {

    private static final Logger log = LoggerFactory.getLogger(TransactionRetryExecutor.class);
    private static final int MAX_ATTEMPTS = 3;

    private final TransactionTemplate readCommittedTemplate;

    public TransactionRetryExecutor(PlatformTransactionManager transactionManager) {
        this.readCommittedTemplate = new TransactionTemplate(transactionManager);
        this.readCommittedTemplate.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        this.readCommittedTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public <T> T execute(Supplier<T> action) {
        RuntimeException last = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                return readCommittedTemplate.execute(status -> action.get());
            } catch (RuntimeException ex) {
                if (isRetryableMySqlLockError(ex) && attempt < MAX_ATTEMPTS) {
                    last = ex;
                    log.warn("Retryable MySQL lock error on attempt {}/{}; retrying transaction.", attempt, MAX_ATTEMPTS);
                    try {
                        Thread.sleep(25L * attempt);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw ex;
                    }
                    continue;
                }
                throw ex;
            }
        }
        throw last != null ? last : new IllegalStateException("Transaction retry exhausted.");
    }

    static boolean isRetryableMySqlLockError(Throwable ex) {
        Throwable cur = ex;
        while (cur != null) {
            if (cur instanceof SQLException sqlEx) {
                int code = sqlEx.getErrorCode();
                if (code == 1213 || code == 1205) {
                    return true;
                }
            }
            cur = cur.getCause();
        }
        return false;
    }
}
