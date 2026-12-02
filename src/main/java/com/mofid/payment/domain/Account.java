package com.mofid.payment.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.domain.Persistable;

@Entity
@Table(name = "account")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Account implements Persistable<String> {

    @Id
    @Column(name = "id", nullable = false, length = 64)
    private String id;

    @Column(name = "balance", nullable = false)
    private long balance;

    @Transient
    @Getter(AccessLevel.NONE)
    private boolean isNew = true;

    public Account(String id, long balance) {
        this.id = id;
        this.balance = balance;
    }

    @Override
    public boolean isNew() {
        return isNew;
    }

    @PostLoad
    @PrePersist
    void markAsNotNew() {
        this.isNew = false;
    }
}
