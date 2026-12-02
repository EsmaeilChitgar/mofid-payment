package com.mofid.payment.repository;

import com.mofid.payment.domain.Account;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AccountRepository extends JpaRepository<Account, String> {

    @Modifying
    @Query("update Account a set a.balance = a.balance + :amount where a.id = :id and a.balance <= :maxBalance")
    int addToBalance(@Param("id") String id, @Param("amount") long amount, @Param("maxBalance") long maxBalance);

    @Modifying
    @Query("update Account a set a.balance = a.balance - :amount where a.id = :id and a.balance >= :amount")
    int subtractFromBalance(@Param("id") String id, @Param("amount") long amount);

    @Query("select a.balance from Account a where a.id = :id")
    Optional<Long> findBalanceById(@Param("id") String id);
}
