package com.mofid.payment.repository;

import com.mofid.payment.domain.ProcessedTransaction;
import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProcessedTransactionRepository extends JpaRepository<ProcessedTransaction, String> {

    @Modifying
    @Query(value = "insert into processed_transaction "
                 + "(transaction_id, type, source_account_id, destination_account_id, amount, created_at) "
                 + "select :transactionId, :type, :sourceAccountId, :destinationAccountId, :amount, :createdAt "
                 + "from (select 1) dummy "
                 + "where not exists (select 1 from processed_transaction where transaction_id = :transactionId)",
           nativeQuery = true)
    int claim(@Param("transactionId") String transactionId,
              @Param("type") String type,
              @Param("sourceAccountId") String sourceAccountId,
              @Param("destinationAccountId") String destinationAccountId,
              @Param("amount") long amount,
              @Param("createdAt") Instant createdAt);
}
