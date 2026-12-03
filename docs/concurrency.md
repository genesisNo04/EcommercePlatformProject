# Concurrency & data integrity

## Summary
A table: problem → technique → where it lives → test that proves it

## 1. Overselling stock               → atomic conditional UPDATE
**Problem.** Checkout read the product's stock, checked it in Java, then saved the new value (check-then-act). Concurrent requests all read the same stock before any of them wrote, so every one passed the check.

**Evidence.** `OrderConcurrencyIntegrationTest.concurrentOrders_shouldNeverOversell`: 
20 concurrent buyers, 1 unit each, stock of 5.

- Before: all 20 orders succeeded on 5 units of stock.
- After: exactly 5 succeeded, 15 get `InsufficientStockException`, final stock is 0. (`@RepeatedTest(5)`, stable across runs.)

**Fix.** The check and the decrement happen in a single SQL statement:

```sql
UPDATE products
SET quantity = quantity - :qty, version = version + 1, ...
WHERE id = :id AND quantity >= :qty
```

The UPDATE locks the row until commit. A waiting transaction rechecks the `WHERE` against the committed value, so once stock runs out it updates 0 rows,
and the service turns that into `InsufficientStockException`.

**Why not `synchronized`?** It only works inside one JVM. With two app instances, each has its own lock. The database row is the one thing all instances share.

## 2. Double cancel                   → SELECT ... FOR UPDATE on the order

**Problem.** Cancelling read the order, checked in Java that it was still cancellable, 
then set it to `CANCELLED` and restocked its items. Concurrent cancels of the same order 
all read the old status, all passed the check, and each one restocked the items again.

**Evidence.** `OrderConcurrencyIntegrationTest.concurrentCancels_shouldRestoreStockOnlyOnce`:
stocks 10, 1 order of 3 units (stock drop to 7), 10 threads cancel same order at once.

- Before: several cancels succeeded and stock was restored more than once (ended above 10).
- After: exactly 1 succeeded, 9 get `InvalidOrderStateException`, final stock is 10. (`@RepeatedTest(5)`, stable across runs.)

**Fix.** Load the order with a row lock before checking it:

```java
@Lock(LockModeType.PESSIMISTIC_WRITE)
Optional<Order> findWithLockByIdAndUserId(Long orderId, Long userId);
```

The first cancel locks the order row until its transaction commits. The others wait at the `SELECT`. When they get the row, they read the committed status `CANCELLED` and are rejected, so the restock runs exactly once.

**Why a lock instead of an atomic UPDATE?** Cancel is several steps across tables: check the status, change it, and restock each item. That doesn't fit in one `UPDATE ... WHERE`. Locking the order row makes it the gatekeeper for the whole operation.

## 3. Pay vs cancel race              → same order lock, shared by both paths
## 4. Lost update on admin edits      → @Version + version in the API (409)
## 5. Deadlocks on multi-item orders  → lock rows in a consistent order (sort by id)
## 6. Transient lock failures         → bounded retry with backoff (OrderRetryFacade)
## 7. Duplicate submits (payment, email) → unique constraints + 23505 → 409
## 8. Stale cache after a sale        → @CacheEvict + transactionAware + immediateWrites
## 9. Database as the final safety net → Flyway, CHECK (quantity >= 0)

## Choosing a technique
When to use: atomic UPDATE vs pessimistic lock vs optimistic lock (your checklist item)

## How it's tested
Testcontainers, CountDownLatch start gate, @RepeatedTest, invariant-based assertions

## Known limitations / next steps
Cart add race, PENDING payment after cancel, stock queries setting ACTIVE, idempotent webhook