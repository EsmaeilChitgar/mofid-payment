package com.mofid.payment.support;

import com.mofid.payment.repository.AccountRepository;
import com.mofid.payment.repository.ProcessedTransactionRepository;
import com.mofid.payment.service.AccountService;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
public abstract class IntegrationTestSupport {

    @Autowired
    protected AccountService accountService;

    @Autowired
    protected AccountRepository accountRepository;

    @Autowired
    protected ProcessedTransactionRepository processedTransactionRepository;

    @BeforeEach
    void resetState() {
        processedTransactionRepository.deleteAll();
        accountRepository.deleteAll();
    }

    protected void givenAccount(String accountId, long balance) {
        accountService.createAccount(accountId, balance);
    }

    protected static <T> List<Future<T>> runConcurrently(int concurrency, List<Callable<T>> tasks) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(Math.min(concurrency, tasks.size()));
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<T>> futures = new ArrayList<>();
            for (Callable<T> task : tasks) {
                futures.add(executor.submit(() -> {
                    start.await();
                    return task.call();
                }));
            }
            start.countDown();
            for (Future<T> future : futures) {
                try {
                    future.get(120, TimeUnit.SECONDS);
                } catch (ExecutionException e) {
                }
            }
            return futures;
        } finally {
            executor.shutdownNow();
        }
    }

    protected static int countSucceeded(List<Future<Boolean>> futures) {
        int succeeded = 0;
        for (Future<Boolean> future : futures) {
            try {
                future.get();
                succeeded++;
            } catch (Exception e) {
            }
        }
        return succeeded;
    }

    protected static void await(CountDownLatch latch) {
        try {
            latch.await(30, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
