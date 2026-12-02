package com.mofid.payment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.mofid.payment.exception.IdempotencyConflictException;
import com.mofid.payment.exception.InsufficientFundsException;
import com.mofid.payment.support.IntegrationTestSupport;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class IdempotencyTest extends IntegrationTestSupport {

    @Autowired
    private BalanceService balanceService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void aRepeatedCreditIsAppliedOnce() {
        givenAccount("A", 0);

        balanceService.credit("A", 100, "TX-1");
        balanceService.credit("A", 100, "TX-1");

        assertThat(balanceService.getBalance("A")).isEqualTo(100);
    }

    @Test
    void aRepeatedDebitIsAppliedOnce() {
        givenAccount("A", 1_000);

        balanceService.debit("A", 100, "TX-1");
        balanceService.debit("A", 100, "TX-1");

        assertThat(balanceService.getBalance("A")).isEqualTo(900);
    }

    @Test
    void aRepeatedTransferIsAppliedOnce() {
        givenAccount("A", 1_000);
        givenAccount("B", 0);

        balanceService.transfer("A", "B", 300, "TX-1");
        balanceService.transfer("A", "B", 300, "TX-1");

        assertThat(balanceService.getBalance("A")).isEqualTo(700);
        assertThat(balanceService.getBalance("B")).isEqualTo(300);
    }

    @Test
    void aTransactionIdUsedForADifferentOperationIsRejected() {
        givenAccount("A", 1_000);
        givenAccount("B", 0);

        balanceService.credit("A", 100, "TX-1");

        assertThatThrownBy(() -> balanceService.credit("A", 200, "TX-1"))
                .isInstanceOf(IdempotencyConflictException.class);
        assertThatThrownBy(() -> balanceService.debit("A", 100, "TX-1"))
                .isInstanceOf(IdempotencyConflictException.class);
        assertThatThrownBy(() -> balanceService.transfer("A", "B", 100, "TX-1"))
                .isInstanceOf(IdempotencyConflictException.class);

        assertThat(balanceService.getBalance("A")).isEqualTo(1_100);
        assertThat(balanceService.getBalance("B")).isZero();
    }

    @Test
    void aRejectedDebitLeavesNoRecordSoItCanBeRetried() {
        givenAccount("A", 100);

        assertThatThrownBy(() -> balanceService.debit("A", 500, "TX-1"))
                .isInstanceOf(InsufficientFundsException.class);

        balanceService.credit("A", 1_000, "TX-2");
        balanceService.debit("A", 500, "TX-1");

        assertThat(balanceService.getBalance("A")).isEqualTo(600);
    }

    @Test
    void concurrentDuplicateCreditsAreAppliedOnce() throws Exception {
        givenAccount("A", 0);

        List<Callable<Boolean>> tasks = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            tasks.add(() -> {
                balanceService.credit("A", 100, "TX-1");
                return true;
            });
        }
        List<Future<Boolean>> futures = runConcurrently(50, tasks);

        assertThat(countSucceeded(futures)).isGreaterThanOrEqualTo(1);
        assertThat(balanceService.getBalance("A")).isEqualTo(100);
    }

    @Test
    void concurrentDuplicateDebitsAreAppliedOnce() throws Exception {
        givenAccount("A", 1_000);

        List<Callable<Boolean>> tasks = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            tasks.add(() -> {
                balanceService.debit("A", 100, "TX-1");
                return true;
            });
        }
        List<Future<Boolean>> futures = runConcurrently(50, tasks);

        assertThat(countSucceeded(futures)).isGreaterThanOrEqualTo(1);
        assertThat(balanceService.getBalance("A")).isEqualTo(900);
    }

    @Test
    void concurrentDuplicateTransfersAreAppliedOnce() throws Exception {
        givenAccount("A", 1_000);
        givenAccount("B", 0);

        List<Callable<Boolean>> tasks = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            tasks.add(() -> {
                balanceService.transfer("A", "B", 300, "TX-1");
                return true;
            });
        }
        List<Future<Boolean>> futures = runConcurrently(50, tasks);

        assertThat(countSucceeded(futures)).isGreaterThanOrEqualTo(1);
        assertThat(balanceService.getBalance("A")).isEqualTo(700);
        assertThat(balanceService.getBalance("B")).isEqualTo(300);
    }

    @Test
    void aDuplicateThatArrivesWhileTheFirstIsRunningIsAppliedOnlyOnce() throws Exception {
        givenAccount("A", 1_000);

        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            CountDownLatch transactionClaimed = new CountDownLatch(1);
            CountDownLatch release = new CountDownLatch(1);
            TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);

            Future<?> holder = executor.submit(() -> transactionTemplate.executeWithoutResult(status -> {
                balanceService.credit("A", 100, "TX-1");
                transactionClaimed.countDown();
                await(release);
            }));

            assertThat(transactionClaimed.await(30, TimeUnit.SECONDS)).isTrue();

            Future<Object> duplicate = executor.submit(() -> {
                try {
                    return balanceService.credit("A", 100, "TX-1");
                } catch (DataIntegrityViolationException e) {
                    return e;
                }
            });

            release.countDown();
            holder.get(30, TimeUnit.SECONDS);

            Object outcome = duplicate.get(30, TimeUnit.SECONDS);
            assertThat(outcome).isInstanceOfAny(Long.class, DataIntegrityViolationException.class);
            if (outcome instanceof Long replayedBalance) {
                assertThat(replayedBalance).isEqualTo(1_100);
            }

            assertThat(balanceService.getBalance("A")).isEqualTo(1_100);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void concurrentRetriesOfDifferentOperationsAreAllApplied() throws Exception {
        givenAccount("A", 10_000);

        List<Callable<Boolean>> tasks = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            String transactionId = "TX-" + i;
            tasks.add(() -> {
                balanceService.debit("A", 10, transactionId);
                return true;
            });
        }
        List<Future<Boolean>> futures = runConcurrently(100, tasks);

        assertThat(countSucceeded(futures)).isEqualTo(100);
        assertThat(balanceService.getBalance("A")).isEqualTo(9_000);
    }

    @Test
    void theSameTransactionIdOnTwoDifferentAccountsIsAppliedOnlyOnce() throws Exception {
        givenAccount("A", 1_000);
        givenAccount("B", 1_000);

        List<Future<Boolean>> futures = runConcurrently(2, List.of(
                () -> {
                    balanceService.credit("A", 100, "TX-1");
                    return true;
                },
                () -> {
                    balanceService.credit("B", 100, "TX-1");
                    return true;
                }));

        assertThat(balanceService.getBalance("A") + balanceService.getBalance("B")).isEqualTo(2_100);
    }
}
