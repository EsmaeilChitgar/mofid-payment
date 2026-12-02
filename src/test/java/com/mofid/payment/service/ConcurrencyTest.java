package com.mofid.payment.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.mofid.payment.exception.InsufficientFundsException;
import com.mofid.payment.support.IntegrationTestSupport;
import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class ConcurrencyTest extends IntegrationTestSupport {

    @Autowired
    private BalanceService balanceService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManager entityManager;

    @Test
    void ofTwoConcurrentDebitsOfSevenHundredOnlyOneSucceeds() throws Exception {
        givenAccount("A", 1_000);

        List<Future<Boolean>> futures = runConcurrently(2, List.of(
                () -> {
                    balanceService.debit("A", 700, "TX-1");
                    return true;
                },
                () -> {
                    balanceService.debit("A", 700, "TX-2");
                    return true;
                }));

        assertThat(countSucceeded(futures)).isEqualTo(1);
        assertThat(rejectionOf(futures)).isInstanceOf(InsufficientFundsException.class);
        assertThat(balanceService.getBalance("A")).isEqualTo(300);
    }

    @Test
    void aThousandConcurrentDebitsNeverOverspendTheBalance() throws Exception {
        givenAccount("A", 100_000);

        List<Callable<Boolean>> tasks = new ArrayList<>();
        for (int i = 0; i < 1_000; i++) {
            String transactionId = "TX-" + i;
            tasks.add(() -> {
                balanceService.debit("A", 100, transactionId);
                return true;
            });
        }
        List<Future<Boolean>> futures = runConcurrently(1_000, tasks);

        assertThat(countSucceeded(futures)).isEqualTo(1_000);
        assertThat(balanceService.getBalance("A")).isZero();
    }

    @Test
    void concurrentDebitsThatCanNotAllSucceedLeaveTheExactRemainingBalance() throws Exception {
        givenAccount("A", 1_000);

        List<Callable<Boolean>> tasks = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            String transactionId = "TX-" + i;
            tasks.add(() -> {
                balanceService.debit("A", 300, transactionId);
                return true;
            });
        }
        List<Future<Boolean>> futures = runConcurrently(10, tasks);

        assertThat(countSucceeded(futures)).isEqualTo(3);
        assertThat(rejectionOf(futures)).isInstanceOf(InsufficientFundsException.class);
        assertThat(balanceService.getBalance("A")).isEqualTo(100);
    }

    @Test
    void operationsOnDifferentAccountsStayCorrectWhenTheyRunAtTheSameTime() throws Exception {
        int accountCount = 10;
        int operationsPerAccount = 100;
        for (int i = 0; i < accountCount; i++) {
            givenAccount("ACC-" + i, 0);
        }

        List<Callable<Boolean>> tasks = new ArrayList<>();
        for (int i = 0; i < accountCount; i++) {
            for (int j = 0; j < operationsPerAccount; j++) {
                String accountId = "ACC-" + i;
                String transactionId = "TX-" + i + "-" + j;
                tasks.add(() -> {
                    balanceService.credit(accountId, 10, transactionId);
                    return true;
                });
            }
        }
        List<Future<Boolean>> futures = runConcurrently(100, tasks);

        assertThat(countSucceeded(futures)).isEqualTo(accountCount * operationsPerAccount);
        for (int i = 0; i < accountCount; i++) {
            assertThat(balanceService.getBalance("ACC-" + i)).isEqualTo(10L * operationsPerAccount);
        }
    }

    @Test
    void transfersInBothDirectionsDoNotDeadlock() throws Exception {
        givenAccount("A", 10_000);
        givenAccount("B", 10_000);

        List<Callable<Boolean>> tasks = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            String forward = "TX-AB-" + i;
            String backward = "TX-BA-" + i;
            tasks.add(() -> {
                balanceService.transfer("A", "B", 100, forward);
                return true;
            });
            tasks.add(() -> {
                balanceService.transfer("B", "A", 100, backward);
                return true;
            });
        }
        List<Future<Boolean>> futures = runConcurrently(20, tasks);

        assertThat(countSucceeded(futures)).isEqualTo(100);
        assertThat(balanceService.getBalance("A")).isEqualTo(10_000);
        assertThat(balanceService.getBalance("B")).isEqualTo(10_000);
    }

    @Test
    void anOperationOnAnotherAccountIsNotBlockedByALockedAccount() throws Exception {
        givenAccount("A", 1_000);
        givenAccount("B", 1_000);

        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            CountDownLatch accountLocked = new CountDownLatch(1);
            CountDownLatch release = new CountDownLatch(1);
            TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);

            Future<?> holder = executor.submit(() -> transactionTemplate.executeWithoutResult(status -> {
                entityManager.createNativeQuery("select id from account where id = 'A' for update").getResultList();
                accountLocked.countDown();
                await(release);
            }));

            assertThat(accountLocked.await(30, TimeUnit.SECONDS)).isTrue();

            Duration elapsed = timed(() -> balanceService.debit("B", 100, "TX-B"));

            assertThat(elapsed).isLessThan(Duration.ofSeconds(10));
            assertThat(balanceService.getBalance("B")).isEqualTo(900);

            release.countDown();
            holder.get(30, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }
    }

    private static Throwable rejectionOf(List<Future<Boolean>> futures) {
        for (Future<Boolean> future : futures) {
            try {
                future.get();
            } catch (ExecutionException e) {
                return e.getCause();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError(e);
            }
        }
        throw new AssertionError("no operation was rejected");
    }

    private static Duration timed(Runnable operation) {
        long start = System.nanoTime();
        operation.run();
        return Duration.ofNanos(System.nanoTime() - start);
    }
}
