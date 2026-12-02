# Concurrent Balance Service

A Java 21 / Spring Boot implementation of the *Concurrent Balance Service* coding challenge.

The service keeps account balances correct when many requests hit it at the same time. Every money
moving operation is idempotent, transfers are atomic, and operations on different accounts never
wait for each other.

## Build and run

```bash
./mvnw test        # or: mvn test
./mvnw spring-boot:run
```

The service listens on `http://localhost:8080` and stores its data in an in memory H2 database, so
nothing has to be installed to run it. The H2 console is available at `http://localhost:8080/h2-console`
(JDBC URL `jdbc:h2:mem:balance`, user `sa`, no password).

## API

The challenge asks for the `BalanceService` interface; the HTTP API on top of it is optional and
only a thin adapter.

```java
public interface BalanceService {
    long credit(String accountId, long amount, String transactionId);
    long debit(String accountId, long amount, String transactionId);
    long transfer(String sourceAccountId, String destinationAccountId, long amount, String transactionId);
    long getBalance(String accountId);
}
```

The three money moving operations return the resulting balance of the account the operation was
applied to: the credited or debited account for `credit` and `debit`, the source account for
`transfer`. A repeated request returns the same balance, because the second execution does not
change anything.

The HTTP endpoints:

| Method | Path                                | Body                                                        | Result                       |
|--------|-------------------------------------|-------------------------------------------------------------|------------------------------|
| POST   | `/api/v1/accounts`                     | `{"accountId":"A","initialBalance":1000}`                    | `201` + balance              |
| POST   | `/api/v1/balances/credit`              | `{"accountId":"A","amount":500,"transactionId":"TX-1"}`      | `200` + balance of A         |
| POST   | `/api/v1/balances/debit`               | `{"accountId":"A","amount":200,"transactionId":"TX-2"}`      | `200` + balance of A         |
| POST   | `/api/v1/balances/transfer`            | `{"sourceAccountId":"A","destinationAccountId":"B", ...}`     | `200` + balance of the source |
| GET    | `/api/v1/accounts/{accountId}/balance` | -                                                           | `200` + balance              |

Errors are returned as `{"error":"insufficient_funds","message":"..."}` with the status `400`
(invalid request), `404` (unknown account) or `409` (not enough money, duplicate account, reused
transaction id).

```bash
curl -X POST http://localhost:8080/api/v1/accounts \
  -H 'Content-Type: application/json' -d '{"accountId":"A","initialBalance":1000}'

curl -X POST http://localhost:8080/api/v1/balances/credit \
  -H 'Content-Type: application/json' -d '{"accountId":"A","amount":500,"transactionId":"TX-1"}'

curl -X POST http://localhost:8080/api/v1/balances/transfer \
  -H 'Content-Type: application/json' \
  -d '{"sourceAccountId":"A","destinationAccountId":"B","amount":300,"transactionId":"TX-2"}'

curl http://localhost:8080/api/v1/accounts/A/balance
```

## Architecture

```text
api/          BalanceController, AccountController
dto/          The request and response bodies of the HTTP API
service/      BalanceService (the required interface), DefaultBalanceService, AccountService
domain/       Account, ProcessedTransaction, OperationType
repository/   AccountRepository, ProcessedTransactionRepository
notification/ NotificationCommand, NotificationCommandHandler, NotificationCommandPublisher
exception/    The errors the service reports, and ApiExceptionHandler, which maps them to responses
```

The service is a plain layered design. The controller validates the request and calls the service,
the service owns the rules and runs inside a database transaction, the repositories read and write
the two tables.

There are only two tables:

- `account` – `id`, `balance`.
- `processed_transaction` – one row per money moving operation that was applied. Its primary key
  is the client supplied `transaction_id`, and it also stores the operation type, the accounts and
  the amount.

`AccountService` exists because the required interface has no method to create an account; without
it there would be nothing to move money between.

## Concurrency

**How thread safety is guaranteed.** Every operation that changes a balance runs in a transaction
and applies the change with a single conditional UPDATE that the database executes atomically:

```sql
update account set balance = balance - :amount where id = :id and balance >= :amount
update account set balance = balance + :amount where id = :id and balance <= :maxBalance
```

The check (enough money, room for the credit) and the change (the new balance) are the same
statement, so no other transaction can sneak in between them. The UPDATE also acquires an
exclusive row lock on the touched account, held until the transaction commits or rolls back.
Therefore:

- Two operations on the **same** account are serialized. The second one reads the balance the first
  one committed, never a stale one. There is no lost update and the balance can never go negative,
  because the check `balance >= amount` is evaluated against the locked value.
- Two operations on **different** accounts lock different rows and run in parallel. They never wait
  for each other.
- A transfer locks **both** rows, so nobody can read one half of the transfer.

`getBalance` does not take a lock. It does not need one: a transfer changes both balances inside a
single transaction, so a reader sees the state before or after the transfer, never a half finished
one.

**Why this approach.** The alternative, optimistic locking with a `@Version` column, would make two
concurrent debits both pass the balance check on stale data and one of them would fail at commit
time with an `OptimisticLockingFailureException`. That exception is an implementation detail that
would leak into the API, and the caller would have to retry. With the conditional UPDATE the
outcome is decided by the business rule itself: the request that gets the lock second sees the
real balance and the `balance >= :amount` predicate rejects it without any exception. The check
happens in the database, not in Java code, and the transaction stays short — the lock is held only
for the duration of the UPDATE.

**What happens to concurrent operations on one account.** They are applied one after the other, in
the order in which they get the lock. The result is the same as if they had been executed
sequentially. `ConcurrencyTest` shows this with two concurrent debits of 700 from a balance of
1000: exactly one succeeds, the other is rejected, and the balance ends at 300.

## Idempotency

`transactionId` identifies one financial operation. Repeating a request with the same transaction
id must not move money twice.

**How a second execution is prevented.** The transaction id is the primary key of the
`processed_transaction` table, and a request *claims* it with a single statement that the database
evaluates atomically:

```sql
insert into processed_transaction (transaction_id, type, source_account_id, destination_account_id, amount, created_at)
select :transactionId, :type, :sourceAccountId, :destinationAccountId, :amount, :createdAt
from (select 1) dummy
where not exists (select 1 from processed_transaction where transaction_id = :transactionId)
```

The statement inserts a row only if the transaction id is still free, so the claim and the check
are the same thing. The claim happens **before** the balance is changed, in the same transaction,
so a request either claims the id *and* moves the money, or it does neither.

- The claim returns one row: this request owns the transaction id and applies the balance change.
- The claim returns no row: the transaction id was already used. The stored record is read and
  compared with the request. If it is the same operation, the request is a replay and the current
  balance is returned without touching the money. If it is a different operation, the request is
  rejected with `IdempotencyConflictException`.

**How concurrent duplicates are handled.** Two requests with the same transaction id that arrive at
the same time both try to claim it. The unique index on the transaction id decides: the first one
that inserts wins, the second one waits for that insert and is then rejected by the database with a
unique constraint violation (`409 duplicate_transaction`). Because the claim comes first, the loser
never touched a balance, so there is nothing to undo and the money moved exactly once. A duplicate
that arrives *after* the first request committed does not race at all: it finds the record, and it
gets the balance of the first request back.

**A transaction id that is reused for a different operation** (a different amount, another account
or another type) is a client error. Replaying the first result would be wrong, so the request is
rejected with `IdempotencyConflictException`.

**Rejected operations leave no record.** A debit that is refused because the balance is too low
never changes anything, so it writes no record and the transaction id can be used again later.
Only operations that were actually applied are remembered.

## Transfer

**How the atomicity is guaranteed.** A transfer is a single database transaction. It claims the
transaction id, debits the source with a conditional UPDATE, credits the destination and commits
all of that together. If any step fails, the transaction is rolled back and neither account has
changed. There is no state in which the money left the source account but did not arrive at the
destination account. The test `transferWithInsufficientFundsChangesNeitherAccount` pins this down.

**Is there a deadlock risk?** Yes, in the naive implementation: a transfer from A to B and a
transfer from B to A running at the same time can each hold the lock of one account and wait for
the other.

**How it is avoided.** Both rows are always touched in the **same order**: the account with the
smaller id first, then the other one. `transfer(A, B)` and `transfer(B, A)` therefore both touch A
first and can not form a cycle. The test `transfersInBothDirectionsDoNotDeadlock` runs 100
transfers in both directions at the same time and checks that the total is unchanged.

## Validation

| Situation                                | Result                                            |
|------------------------------------------|---------------------------------------------------|
| `amount <= 0`                           | `InvalidTransactionException` (HTTP `400`)        |
| blank account id or transaction id       | `InvalidTransactionException` (HTTP `400`)        |
| unknown account                          | `AccountNotFoundException` (HTTP `404`)           |
| not enough money                         | `InsufficientFundsException` (HTTP `409`)          |
| transfer to the same account             | `InvalidTransactionException` (HTTP `400`)        |
| transaction id reused for another operation | `IdempotencyConflictException` (HTTP `409`)     |

**Transfer to the same account.** The service rejects it with `InvalidTransactionException`. A
transfer to the same account has no meaningful effect, and silently accepting it would make the
client believe that money was moved while the balance only stayed the same. Rejecting it is the
clearer contract.

## Testing

```bash
./mvnw test
```

43 tests, all of them integration tests against the real database, because the interesting
behaviour of this service is what happens when several transactions touch the same rows.

| Test class             | What it covers                                                                 |
|-------------------------|---------------------------------------------------------------------------------|
| `BalanceServiceTest`    | credit, debit, transfer, the balance limit, unknown accounts, invalid input       |
| `AccountServiceTest`    | account creation, a duplicate account id, invalid input                           |
| `IdempotencyTest`       | repeated operations, reused transaction ids, concurrent duplicates, retries of rejected operations |
| `ConcurrencyTest`       | competing debits, 1000 concurrent debits, concurrent operations on 10 accounts, transfers in both directions, lock isolation between accounts |
| `BalanceControllerTest` | the HTTP layer, the error mapping and the idempotency over HTTP                  |
| `NotificationTest`     | the notification commands for a credit, a debit and a transfer                    |

The concurrency tests release all their threads at the same time with a latch, so the requests
really do arrive together instead of one after the other.

## Notifications

The challenge does not ask for notifications. This is a schematic of how they would be added, so
the seam is visible without a second source of truth for the balances.

The service does not talk to a notification system directly. It publishes a **command** and the
handling is a separate concern:

```text
DefaultBalanceService  --publish-->  NotificationCommandPublisher
                                              |
                                    (Spring application event)
                                              v
                                    NotificationCommandHandler  -->  LoggingNotificationCommandHandler
```

`NotificationCommand` says what happened and to whom: the transaction id, the operation type, the
account, the amount and the **role** of the account in that operation.

| Operation  | Notification                                           |
|------------|--------------------------------------------------------|
| `credit`   | one command, the credited account is the `RECEIVER`    |
| `debit`    | one command, the debited account is the `SENDER`       |
| `transfer` | two commands: the source is the `SENDER`, the destination is the `RECEIVER` |

A repeated request publishes nothing, because nothing moved.

The handler runs with `@TransactionalEventListener(phase = AFTER_COMMIT)`, so a notification is
only sent for a transaction that actually committed. A rejected transfer sends nothing.

`LoggingNotificationCommandHandler` only writes a log line. It is the place where a mail, an SMS or
a push message would go. Because the command is published inside the transaction that changes the
balance, a real implementation would want an outbox table written in the same transaction instead
of the in memory event, so that a crash between the commit and the send can not lose the
notification.

## Technology and trade-offs

**Java 21, Maven, Spring Boot** are required by the challenge.

**Spring Data JPA and H2** are the only infrastructure I added.

- *Why:* the challenge states that a database is optional and that it must not be added just to
  make the project look more complicated. A database is still the right answer here, because the
  correctness of the service must not depend on there being exactly one process: with a row lock
  in the database, several instances of the service coordinate through the database and the
  balance stays correct. An in memory implementation would have needed a lock per account inside
  one JVM and would have been correct for exactly one instance.
- *What problem it solves:* it provides the row lock that serializes the operations of one account,
  the unique constraint that makes the transaction id idempotent, and the transaction that makes a
  transfer atomic.
- *Trade-off:* the service now needs a database, and every operation is a round trip. In exchange
  it survives a restart of the process and it can be scaled horizontally. H2 is used so that the
  project runs without any setup; the SQL is plain and the same approach works on PostgreSQL or
  MySQL.

**No Redis, no Kafka, no Docker.** Nothing in the challenge needs them, and adding them would have
meant a second source of truth for the balances.

**No events.** The challenge does not ask for them. If notifications or analytics were needed, the
`processed_transaction` table is already the place to publish from, for example through an outbox
table written in the same transaction as the balance change.

## Limitations

- `long` is used for the amounts, as the challenge interface does. Real money needs `BigDecimal`
  with a currency.
- The `processed_transaction` table grows forever. A production version needs a retention policy,
  for example deleting rows that are older than the longest retry window of the clients.
- The H2 console and `ddl-auto: update` are development settings. A real deployment would use
  Flyway or Liquibase for the schema.
- A retry of an operation that was **rejected** is executed again instead of returning the first
  rejection. That is deliberate (see *Idempotency*), but a stricter contract would replay the
  original outcome.

## With more time

- Replace H2 with PostgreSQL and run the same tests against it with Testcontainers.
- Add a metric for the number of rejected and duplicated operations, and a health check that
  reports the age of the oldest unprocessed event.
- Add a per account rate limit, so a stolen card can not be used to hammer the service.
