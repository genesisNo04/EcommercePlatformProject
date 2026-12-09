# Concurrency & data integrity

## Summary
Every fix below is backed by an integration test against real PostgreSQL (and Redis, for caching) via Testcontainers.

| # | Problem | Technique | Where it lives | Proven by |
|---|---------|-----------|----------------|-----------|
| 1 | [Overselling stock](#1-overselling-stock--atomic-conditional-update) | Atomic conditional `UPDATE ... WHERE quantity >= :qty` | `ProductRepository.decreaseStock` | `concurrentOrders_shouldNeverOversell` |
| 2 | [Double cancel](#2-double-cancel--select--for-update-on-the-order) | Pessimistic lock (`SELECT ... FOR UPDATE`) on the order | `OrderRepository.findWithLockByIdAndUserId` | `concurrentCancels_shouldRestoreStockOnlyOnce` |
| 3 | [Pay vs cancel race](#3-pay-vs-cancel-race--same-order-lock-shared-by-both-paths) | Same order lock on every writing path | `OrderServiceImpl`, `PaymentServiceImpl` | `concurrentPayAndCancel_onlyOneWinsPerOrder` |
| 4 | [Lost update on admin edits](#4-lost-update-on-admin-edits--version--version-in-the-api-409) | Optimistic locking (`@Version`), version sent by the client → 409 | `Product`, `ProductServiceImpl` | `putProduct_whenProductSoldAfterAdminLoadedIt_returnsConflict` |
| 5 | [Deadlocks](#5-deadlocks-on-multi-item-orders--lock-rows-in-a-consistent-order-sort-by-id) | Lock rows in a consistent order (sort by product id) | `createOrder`, `checkoutCart`, `restoreStock` | `concurrentOrders_withOppositeItemOrder_shouldNotDeadlock` |
| 6 | [Transient lock failures](#6-transient-lock-failures--bounded-retry-with-backoff-orderretryfacade) | Bounded retry with backoff + jitter, new transaction per attempt → 409 | `OrderRetryFacade` | `OrderRetryFacadeTest` |
| 7 | [Duplicate submits](#7-duplicate-submits-payment-email--unique-constraints--23505--409) | Unique constraints; SQLState `23505` → 409 | `V1__init_schema.sql`, `GlobalExceptionHandler` | `concurrentOrders_submitPaymentMultipleTimes_shouldSuccessOnlyOnce`, `concurrentCreateUser_sameEmail_onlyOneSucceeds` |
| 8 | [Stale cache](#8-stale-cache-after-a-sale--cacheevict--transactionaware--immediatewrites) | `@CacheEvict` after commit, synchronous Redis writes | `ProductStockService`, `RedisConfig` | `ProductCacheIntegrationTest` |
| 9 | [Database safety net](#9-database-as-the-final-safety-net--flyway-check-quantity--0) | Flyway migrations, `CHECK (quantity >= 0)`, `ddl-auto=validate` | `db/migration/V1`, `V2` | `updateQuantity_toNegative_isRejectedByCheckConstraint` |

## 1. Overselling stock → atomic conditional UPDATE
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

## 2. Double cancel → SELECT ... FOR UPDATE on the order

**Problem.** Cancelling read the order, checked in Java that it was still cancellable, 
then set it to `CANCELLED` and restocked its items. Concurrent cancels of the same order 
all read the old status, all passed the check, and each one restocked the items again.

**Evidence.** `OrderConcurrencyIntegrationTest.concurrentCancels_shouldRestoreStockOnlyOnce`:
stock of 10, one order of 3 units (stock drops to 7), 10 threads cancel the same order at once.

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

**Fix.** Every path that changes an order loads it through the same locked lookup from section 2 (`getOrderByIdAndUserIdForUpdate`): `cancelOrder`, `submitPayment`, `confirmPayment` and `updatePayment`. 
Whoever locks the order first wins; the other waits, then reads `PAID` or `CANCELLED` and is rejected with `InvalidOrderStateException`. Read-only `getPaymentByOrderId` keeps the plain lookup.
Locks make requests take turns, and the state machine rejects whichever comes second (`CANCELLED → PAID` isn't allowed).

**Why must both paths lock?** A row lock only makes others wait if they ask for it too. If cancel locked and confirm-payment did a plain read, the payment path would never wait, and the race would remain. A lock is a rule every writer has to follow.

## 4. Lost update on admin edits → @Version + version in the API (409)

**Problem.** An admin loads a product, edits it, and sends a PUT a few minutes later. 
If a customer bought units in between, the PUT, built from the old read, overwrote the quantity with a stale value.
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

## 5. Deadlocks on multi-item orders → lock rows in a consistent order (sort by id)

**Problem.** Each stock `UPDATE` locks its product row, and the lock is held until the whole transaction commits. 
An order for `[A, B]` locks A, then waits for B; an order for `[B, A]` at the same moment locks B, then waits for A. Neither can continue. 
PostgreSQL detects the cycle after `deadlock_timeout` (1 s) and cancels one transaction with `40P01`, so that order fails.

**Evidence.** `OrderConcurrencyIntegrationTest.concurrentOrders_withOppositeItemOrder_shouldNotDeadlock` 
2 products with 1000 in stock, 10 threads;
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

## 6. Transient lock failures → bounded retry with backoff (OrderRetryFacade)

**Problem.** Lock ordering (section 5) prevents the deadlocks we can predict, but not every one (a future code path, locks across tables, a manual script).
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
- **A separate bean, not a method inside `OrderServiceImpl`.** After a deadlock the transaction is already rolled back, so each attempt needs a new one. The facade isn't transactional; every call into `orderService` goes through Spring's proxy and starts a fresh transaction. A retry inside the service would be a self-call that skips the proxy.
- **Bounded, with backoff and jitter.** At most 3 attempts, waiting a little longer each time plus a random delay, so requests that collided don't retry in lockstep and collide again. 

## 7. Duplicate submits (payment, email) → unique constraints + 23505 → 409

**Problem.** Double-clicks, client retries and multiple tabs send the same "create" request several times at once. Both cases are check-then-insert: each request checks "does it already exist?", sees no, and tries to insert. The unique constraints on `payments.order_id` and `users.email` already blocked the second insert, but the resulting `DataIntegrityViolationException` wasn't handled, so an ordinary double-click returned **500 Internal Server Error**.

**Evidence.**

`OrderConcurrencyIntegrationTest.concurrentOrders_submitPaymentMultipleTimes_shouldSuccessOnlyOnce`: 10 concurrent payment submits for one order.

- Before (without the order lock): 1 succeeded, the rest hit the unique constraint → 500.
- After: 1 succeeds, 9 get `DuplicateResourceException` → 409.

`UserConcurrencyIntegrationTest.concurrentCreateUser_sameEmail_onlyOneSucceeds`: 10 concurrent registrations with the same email.

- Before: 1 succeeded; requests that got past the Java check failed in the database → 500.
- After: 1 succeeds; the other 9 are rejected either by the Java check (`DuplicateResourceException`) or by the database (`DataIntegrityViolationException`), and both return 409. The test asserts the total, since which layer catches each request depends on timing.

**Fix.**

- **Payment: lock the order, keep the constraint.** `submitPayment` loads the order with `FOR UPDATE` (section 3), so submits for the same order run one at a time and the second sees the existing payment. `UNIQUE (order_id)` stays as the final guarantee.
- **Registration: only the constraint can guarantee it.** The user doesn't exist yet, so there is no row to lock. `UNIQUE (email)` is the real protection; the Java check just gives a friendlier error in the common case.
- **Map the database error to the right status.**

```java
boolean isUniqueViolation = ex.getMostSpecificCause() instanceof SQLException sqlEx
        && "23505".equals(sqlEx.getSQLState());
if (!isUniqueViolation) {
    return handleException(ex, request);   // other integrity errors are bugs → 500
}
// unique violation → 409 RESOURCE_ALREADY_EXISTS
```

**Key point.** You can't lock a row that doesn't exist yet. To guarantee "only one" on insert, the database's unique constraint is the only real protection; application checks just make the common case friendlier.

## 8. Stale cache after a sale → @CacheEvict + transactionAware + immediateWrites

**Problem.** Product details are cached in Redis (10-minute TTL). Stock changes are native SQL updates, which bypass the cache, so after a sale or a cancel, `GET /products/{id}` kept returning the old quantity until the entry expired.

**Evidence.** `ProductCacheIntegrationTest` (real Redis via Testcontainers):

- `getProductById_afterOrderChangesStock_returnsFreshData`: cache the product (50), place an order for 10, read again. Without the eviction: 50 (stale). With it: 40.
- `getProductById_afterOrderCancelled_returnsRestoredStock`: cache, order, read (40, cached), cancel, read again. Without the eviction: 40 (stale). With it: 50.

**Fix.** 

```java
@CacheEvict(value = CacheNames.PRODUCTS, key = "#product.id")
@Transactional(propagation = Propagation.MANDATORY)
public void decreaseStock(Product product, int quantity) { ... }   // same on increaseStock
```

```java
RedisCacheWriter cacheWriter = RedisCacheWriter.create(connectionFactory,
        c -> c.immediateWrites().batchStrategy(BatchStrategies.scan(1000)));

RedisCacheManager.builder(cacheWriter)
        ...
        .transactionAware()   // evict/put run after the DB transaction commits
        .build();
```

- **`transactionAware()`:** the evict runs after commit. Evicting earlier would let a concurrent read load the old value and put it back into the cache.
- **`immediateWrites()`:** the eviction has finished before the method returns (see below)
- **Product list pages aren't evicted** on every sale; that would empty the list cache constantly under load. They use a 1-minute TTL instead, and checkout always re-checks stock in database, so a slightly stale list can't cause an oversell.

**Debugging note: async cache writes in the Spring Data Redis 4.** The first cache test passed in IntelliJ but failed under Maven, and adding debug output made it pass.
That pointed to timing. With Lettuce, Spring Data Redis 4 performs `put`, `evict`, and `clear` asynchronously by default: the method returns before Redis has applied the writes. The assertion ran a few milliseconds after the put was sent and found nothing.
A `Thread.sleep(200)` before assertion confirmed it. This isn't only a test problem: an async evict leaves a short window where a read right after a sale still hits the old entry. 
`immediateWrites()` makes writes synchronous; the cost is one round trip (well under a millisecond). 

## 9. Database as the final safety net → Flyway, CHECK (quantity >= 0)

**Problem.** Every protection so far lives in application code. 
Today's stock queries can't go negative (`WHERE quantity >= :qty`), but nothing stopped a future query that forgets the guard, a batch job, or a manual SQL fix from doing it. 
Separately, the schema was generated by Hibernate (`ddl-auto=update`), which only ever adds things and never tightens them. 
The dev database had drifted from the code without anyone noticing: no `version` column, and `carts.user_id` and `users.created_at` still nullable, while tests on fresh databases looked fine.

**Evidence.** `ProductSchemaConstraintIntegrationTest.updateQuantity_toNegative_isRejectedByCheckConstraint` bypasses the API and the service and runs `UPDATE products SET quantity = -1` with `JdbcTemplate`.

- Before: the update succeeded.
- After: PostgreSQL rejects it (`DataIntegrityViolationException`, SQLState `23514`, check violation) and the quantity is unchanged.

**Fix.** The schema is now owned by Flyway; Hibernate only validates it.

- `V1__init_schema.sql`: baseline matching the entities, with readable constraint names.
- `V2__add_products_quantity_check.sql`:

```sql
ALTER TABLE products
    ADD CONSTRAINT ck_products_quantity_non_negative CHECK (quantity >= 0);
```

```properties
spring.jpa.hibernate.ddl-auto=validate # main and test
```

**Why Flyway.** Every schema change is a reviewed, versioned SQL file. 
Each database records what it has applied (`flyway_schema_history`, with checksums, so an edited migration is refused), 
and every environment (dev, tests, production) builds the same schema from the same files. `validate` stops the app at startup if an entity no longer matches the tables. 
Tests run the real migrations on a fresh PostgreSQL, so the migrations themselves are tested on every build.

## Choosing a technique

**Atomic conditional UPDATE.** Use it when the whole check and change fit in one SQL statement on one row: `UPDATE ... SET quantity = quantity - :qty WHERE id = :id AND quantity >= :qty`. There's no read-then-write gap at all, no lock held in Java, and no extra round trip, which makes it the fastest and simplest option. It doesn't fit multi-step logic, changes across several tables, or decisions that need values read first. Used for: stock decrement and restock (section 1).

**Pessimistic locking (`SELECT ... FOR UPDATE`).** Use it when an operation needs several steps or tables inside one transaction, and conflicts are likely. Lock one "gatekeeper" row (here, the order) before checking it; every path that changes that order must take the same lock, and the others wait their turn. The costs: waiting requests, and deadlock risk when several rows are locked, so lock in a consistent order. Never hold the lock across user think time. Used for: cancel, pay and payment updates (sections 2–3).

**Optimistic locking (`@Version`).** Use it when the read and the write happen in different requests, like an admin who loads a product, edits it for a few minutes, then saves, and conflicts are rare. Nothing is locked: the version travels to the client and back, and a save based on an old version is rejected with 409. Under heavy contention many requests would fail and have to reload, so it's a poor fit for hot rows like checkout. Used for: admin product edits (section 4).

**Rule of thumb.** If it fits in one statement, use an atomic UPDATE. If it's several steps in one short transaction, lock the gatekeeper row. If it spans requests or a human, use a version and return 409.

## How it's tested

- **Real infrastructure.** Integration tests run against PostgreSQL and Redis in Docker via Testcontainers, not H2 or mocks. The fixes depend on real database behavior (row locks, `FOR UPDATE`, re-checking `WHERE` after a wait, deadlock detection, SQLState codes) that an in-memory database or a mock wouldn't show. Each container starts empty, so Flyway applies every migration on each run, which tests the migrations too.
- **Start gate.** Worker threads submit their requests and then wait on a shared `CountDownLatch`; one `countDown()` releases them all at once, so the requests really overlap instead of running one after another.
- **No swallowed failures.** An exception in a worker thread doesn't fail a test on its own, so every `Future` is checked with `get()`, which rethrows it in the test thread. Expected rejections (like `InsufficientStockException`) are caught and counted inside the task; anything unexpected fails the test.
- **Invariants, not fixed outcomes.** Which request wins changes from run to run, so tests assert rules that must always hold: `succeeded + rejected == total`, final stock = initial − (successful orders × quantity), no cancelled order with a successful payment.
- **Repetition.** Concurrency tests are `@RepeatedTest(5)`, so a timing-dependent pass doesn't hide a race.
- **Proving the test proves the fix.** For each fix, the fix was temporarily removed and the test was confirmed to fail (e.g. 20 orders on 5 units of stock; a cached 50 instead of 40), then the fix was restored.
- **Unit tests where timing can't be controlled.** Retry behavior (`OrderRetryFacadeTest`) is tested with mocks that fail a set number of times, so "succeeds on attempt 3" and "gives up after 3" are deterministic.

## Known limitations / next steps

- **Stock adjustments are absolute.** Admin PUT/PATCH sets `quantity` to a number; `@Version` makes that safe, but restocking really means "add 20". Next: a relative `POST /products/{id}/stock-adjustments` (`quantity = quantity + :delta`, no version needed), with PUT/PATCH no longer touching quantity, plus a `stock_movements` audit table (product, delta, reason, order, who, when) written in the same transaction, so `SUM(delta)` always equals current stock.
- **Add-to-cart race.** Two concurrent "add item" requests for the same product in the same cart can create duplicate cart rows or lose a quantity increment (read-modify-write). Next: a unique constraint on `cart_items (cart_id, product_id)` and an upsert (`INSERT ... ON CONFLICT DO UPDATE SET quantity = cart_items.quantity + EXCLUDED.quantity`).
- **Payment stays `PENDING` after its order is cancelled.** Cancel updates the order and stock but leaves the payment record pending. Next: close the payment in the same transaction (e.g. a `CANCELLED` payment status, which needs a migration to update the enum `CHECK` constraint).
- **Restock can reactivate hidden products.** `increaseStock` sets `status = 'ACTIVE'` unconditionally, so cancelling an order for an `INACTIVE` or `DRAFT` product makes it visible again. Next: only switch between `OUT_OF_STOCK` and `ACTIVE`, and leave other statuses alone.
- **Payment confirmation isn't idempotent.** Payment providers deliver callbacks at least once, so the same confirmation can arrive twice; today the second one is rejected as an invalid state. Next: store the provider's event id with a unique constraint and answer repeats with success instead of an error.
- **Duplicate checkout on double-click.** Two identical `POST /orders` requests create two separate orders (both valid as far as the database is concerned), charging stock twice. Next: an `Idempotency-Key` header, stored with a unique constraint, so a repeated request returns the first order.
- **Retry covers only order creation.** `OrderRetryFacade` wraps `createOrder` and `checkoutCart`; a lock failure in cancel or payment endpoints returns 409 without a retry. Acceptable for now (those calls are per-order and rarely contend); extend if logs show conflicts.
- **Product list cache can be up to 1 minute stale.** A deliberate trade-off (see section 8): checkout always re-checks stock in the database, so it can't cause an oversell.
- **Paid orders can't be cancelled.** That needs a refund flow, which isn't available yet.
- **Unpaid orders keep stock reserved indefinitely.** A scheduled job should cancel orders left in PENDING_PAYMENT after a timeout.