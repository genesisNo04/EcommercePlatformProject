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

## 3. Pay vs cancel race → same order lock, shared by both paths

**Problem.** Two different code paths change the same order: the payment provider's callback (`confirmPayment` → `PAID`) and the customer's `cancelOrder` (→ `CANCELLED` + restock). When they ran at the same time, both read `PENDING_PAYMENT` and both passed their checks. An order could end up cancelled and restocked while its payment succeeded: the customer was charged for goods that went back on the shelf.

**Evidence.** `PaymentConcurrencyIntegrationTest.concurrentPayAndCancel_onlyOneWinsPerOrder`: stock of 100, 10 orders of 3 units with submitted payments; for each order, a confirm and a cancel start at the same moment (20 threads).

- Before: orders ended up `CANCELLED` with a `SUCCESS` payment.
- After: exactly 10 succeed and 10 are rejected (one winner per order), no cancelled order has a successful payment, and stock = 100 − (paid orders × 3) (`@RepeatedTest(5)`, stable across runs).

Which side wins varies from run to run, so the test asserts invariants (rules that must always hold) instead of a fixed outcome.

**Fix.** Every path that changes an order loads it through the same locked lookup from section 2 (`getOrderByIdAndUserIdForUpdate`): `cancelOrder`, `submitPayment`, `confirmPayment` and `updatePayment`. Whoever locks the order first wins; the other waits, then reads `PAID` or `CANCELLED` and is rejected with `InvalidOrderStateException`. Read-only `getPaymentByOrderId` keeps the plain lookup.

**Why must both paths lock?** A row lock only makes others wait if they ask for it too. If cancel locked and confirm-payment did a plain read, the payment path would never wait, and the race would remain. A lock is a rule every writer has to follow.

## 4. Lost update on admin edits      → @Version + version in the API (409)

**Problem.** An admin loads a product, edits it, and sends a PUT a few minutes later. 
If a customer bought unit in between, the PUT, built from the old read, overwrote the quantity with stale value.
The sale silently disappeared.

**Evidence.** `ProductIntegrationTest.putProduct_whenProductSoldAfterAdminLoadedIt_returnsConflict`: the admin GETs the product (version 0) and prepares a PUT; a customer then buys 3 units through the order API (version becomes 1); the admin sends the PUT with version 0.

- Before: the PUT returned 200 and restored the old quantity, undoing the sale.
- After: the PUT returns 409 `PRODUCT_HAS_BEEN_MODIFIED` and the product is unchanged.

**Fix.** Optimistic locking: a version number that travels with the data.

```java
@Version
private Long version;
```

- `ProductResponse` includes `version`; PUT/PATCH requests must send it back (`@NotNull` → 400 if missing).
- The service compares the request's version with the current one and throws `ProductVersionConflictException` → 409 if they differ.
- Hibernate checks again at flush (`ObjectOptimisticLockingFailureException` → 409), covering a change that lands between the check and the save.
- The native stock queries bypass Hibernate, so they bump the version themselves (`version = version + 1`). Without that, a sale wouldn't change the version and this check would miss it.

**Why not `SELECT ... FOR UPDATE`?** A row lock lasts one transaction, but this gap spans two HTTP requests and a human thinking in between. A lock can't stay open that long, and even if it could, every checkout would be blocked while an admin edits. A version check costs nothing until a real conflict happens.

## 5. Deadlocks on multi-item orders  → lock rows in a consistent order (sort by id)

**Problem.** Each stock `UPDATE` locks its product row, and the lock is held until the whole transaction commits. 
An order for `[A, B]` locks A, then waits for B; an order for `[B, A]` at the same moment locks B, then waits for A. Neither can continue. 
PostgreSQL detects the cycle after `deadlock_timeout` (1 s) and cancels one transaction with `40P01`, so that order fails.

**Evidence.** `OrderConcurrencyIntegrationTest.concurrentOrders_withOppositeItemOrder_shouldNotDeadlock` 
2 products with 1000 in stocks, 10 threads;
20 concurrent orders of 10 units each, 10 as `[A, B]` and 10 as `[B, A]`.

- Before: some orders failed with a deadlock error (`40P01`).
- After: all 20 succeed and both products end at 800 (`@RepeatedTest(5)`, stable across runs).

**Fix.** Every path that locks several products sorts them by product id first: `createOrder`, `checkoutCart` and `restoreStock` (cancel).

```java
List<OrderItem> items = request.items()
                .stream()
                .sorted(Comparator.comparing(CreateOrderItemRequest::productId))
                .map(item -> createOrderItem(item, order))
                .toList();
```
If every transaction takes locks in the same order (A before B), no cycle can form: the second transaction simply waits behind the first.

**Why sort instead of retry?** Sorting prevents the deadlock; a retry only recovers after one has already cost a failed transaction and a one-second wait. The retry in section 6 remains as a safety net for lock failures that ordering can't prevent.

## 6. Transient lock failures         → bounded retry with backoff (OrderRetryFacade)

**Problem.** Lock ordering (section 5) prevents the deadlocks we can predict, but not every one (a future code path, locks across table, a manual script).
When PostgreSQL cancels a transaction with a deadlock or lock failure, the order fails, even though running it again a moment later would succeed.

**Evidence.** `OrderRetryFacadeTest`

- `createOrder_retryToRecover_...` / `checkoutCart_retryToRecover_...`: fails twice, succeeds on the third attempt.
- `checkoutCart_retryMaxOut_...`: still failing after 3 attempts → the exception is rethrown.
- `checkoutCart_noRetryOnBusinessError_...`: `InsufficientStockException` is not retried.

- Before: a lock failure surfaced as a generic 500.
- After: retried up to 3 times; if it still fails, the client gets 409 `REQUEST_CONFLICT_TRY_AGAIN`.

**Fix.** `OrderRetryFacade` wraps `createOrder` and `checkoutCart`:

```java
private OrderResponse withRetry(Supplier<OrderResponse> action, Long userId) {
    for (int attempt = 1; ; attempt++) {
        try {
            return action.get();
        } catch (PessimisticLockingFailureException e) {   // deadlock (40P01), lock timeout
            if (attempt == MAX_ATTEMPTS) {
                throw e;                                   // → 409 via GlobalExceptionHandler
            }
            log.warn("Lock conflict, retrying attempt={} userId={}", attempt, userId);
            sleepWithBackOff(attempt);                     // linear backoff + random jitter
        }
    }
}
```

**Design choices.**

- **Only lock failures are retried.** They are temporary. Out-of-stock, validation and constraint errors (`23xxx`) give the same answer every time, so retrying would only add load or hide bugs.
- **A separate bean, not a method inside `OrderServiceImpl`.** After a deadlock the transaction is already roll back, so each attempt needs a new one. The facade isn't transactional; every call into `orderService` goes through Spring's proxy and starts a fresh transaction. A retry inside the service would be self-call that skips the proxy.
- **Bounded, with backoff and jitter.** At most 3 attempts, waiting a little longer each time plus a random delay, so requests that collided don't retry in lockstep and collide again. 

## 7. Duplicate submits (payment, email) → unique constraints + 23505 → 409

**Problem.** User can try multiple time to submit payment, or register account with same email. Since no row has been created yet, we cannot lock the row.

**Evidence.** 

`concurrentOrders_submitPaymentMultipleTimes_shouldSuccessOnlyOnce` 
10 concurrent submit payment for 1 order

- Before: 1 order will have 10 payments
- After: Only 1 submit is success, 9 failed with `DuplicateResourceException`

`UserConcurrencyIntegrationTest.concurrentCreateUser_sameEmail_onlyOneSucceeds`
10 concurrent create users with same email address

- Before: 10 users with same email is created
- After: Only 1 user created success, 9 failed with `DuplicateResourceException`

**Fix.** Add unique constrain for order_id in payment table, and email unique constraint in user table

```sql
CONSTRAINT uk_payments_order_id       UNIQUE (order_id)
```

```sql
CONSTRAINT uk_users_email        UNIQUE (email)
```

## 8. Stale cache after a sale        → @CacheEvict + transactionAware + immediateWrites
## 9. Database as the final safety net → Flyway, CHECK (quantity >= 0)

## Choosing a technique
When to use: atomic UPDATE vs pessimistic lock vs optimistic lock (your checklist item)

## How it's tested
Testcontainers, CountDownLatch start gate, @RepeatedTest, invariant-based assertions

## Known limitations / next steps
Cart add race, PENDING payment after cancel, stock queries setting ACTIVE, idempotent webhook