# Idempotency keys

## 1. When a retry arrives before the first request finishes

The retry waits at its `INSERT` into the idempotency table, because the first request's key row is not committed yet. What happens next depends on how the first request ends.

| First request | Retry's `INSERT`                      | What the client gets                           |
|---------------|---------------------------------------|------------------------------------------------|
| Commits       | Fails with unique violation `23505`   | The stored response, replayed (e.g. order #42) |
| Rolls back    | Succeeds, because the key row is gone | A fresh run that creates the order itself      |

A failed `INSERT` does not mean a failed request. It means the work was already done, so the server returns that earlier answer. From the client's side, the retry succeeds with the original result.

## 2. How two requests overlap

The client's timeout and the server's work are not connected, so a retry can start while the first request is still running.

- **The client gives up too early.** A mobile app waits 5 seconds; the order takes 6 on the server (slow database, a row lock, a garbage-collection pause). The client retries, but the server doesn't know it gave up and keeps running the first request.
- **Double-clicks and two tabs.** The user clicks "Place order" twice within 200 ms, so both requests are in flight together.
- **Infrastructure retries.** Load balancers, API gateways and HTTP client libraries can retry on a dropped connection while the first attempt is still being processed.

## 3. Client backoff and server guarantees

Good clients retry with backoff and jitter: wait a little, then longer, plus a random amount, and give up after a few tries. The `OrderFacade` uses the same idea on the server side. This reduces overlaps and avoids flooding a struggling server.

Waiting cannot guarantee the first request has finished. The client doesn't know how long the server needs, and not every client behaves well. The server stays correct for any timing through the unique constraint on the key and the wait at `INSERT`, without trusting the client.

## 4. Request layers

POST requests that create a resource (an order or a payment) pass through these layers:
`controller → facade → executor → executeOnce (@Transactional) → service`

| Layer                                   | Transactional | Its one job                                                                                  |
|-----------------------------------------|---------------|----------------------------------------------------------------------------------------------|
| Controller                              | no            | read the `Idempotency-Key` header, the body and the user                                     |
| Facade (`OrderFacade`, `PaymentFacade`) | no            | build the `IdempotencyRequest` (key + fingerprint); `OrderFacade` also retries lock failures |
| `IdempotencyExecutor`                   | no            | call `executeOnce`; on key conflict, replay the stored response                              |
| executeOnce                             | yes           | claim the key, run the service, store the response; all or nothing                           |
| Service                                 | joins it      | the business logic; knows nothing about the keys                                             |

When a client makes a request to the controller, the controller sends the request to the facade with all the required metadata.
The facade will create the `IdempotencyRequest`, compute the request fingerprint (see Request fingerprint below), and pass it to `IdempotencyExecutor` to call `executeOnce`.
In `executeOnce` claims the key, calls the service and stores the response body and status with the key row.
If anything fails, the key row rolls back with the work.
The executor never checks for an existing key first. It always calls `executeOnce`, and the database's unique index on `(user_id, idempotency_key)` decides: if the insert fails with a duplicate-key error, the executor replays the stored response instead.
A "check, then insert" would have a race: two concurrent requests could both see "no key" and both run.

The executor is outside `executeOnce`'s transaction because a duplicate-key error breaks that transaction: the replay lookup needs a new one, in a different bean so Spring's `@Transactional` proxy applies.
`OrderFacade`'s lock retry is outside it too, so each attempt gets a fresh transaction.

## 5. How the executor routes errors

The executor sits between `executeOnce` and the client. It catches only the error that means
"this key was already used", replays for that one, and lets every other exception pass through unchanged.

| Exception from `executeOnce`                                                         | Executor            | The client gets                                                |
|--------------------------------------------------------------------------------------|---------------------|----------------------------------------------------------------|
| `DataIntegrityViolationException` on `uk_idempotency_keys_user_key`                  | Caught → `replay`   | See the next table                                             |
| `DataIntegrityViolationException` on another constraint (e.g. one payment per order) | Rethrown unchanged  | `409` from its handler (`500` if it is not a unique violation) |
| `PessimisticLockingFailureException` (deadlock, lock timeout)                        | Not caught          | `OrderFacade.withRetry` retries; `409` after 3 failed attempts |
| Business errors (out of stock, invalid state, not found)                             | Not caught          | Their own handlers (`400`, `404`)                              |

`replay` runs only after the database rejected the key `INSERT`, so the key row should exist:

| Situation                                                | Result                                                                                |
|----------------------------------------------------------|---------------------------------------------------------------------------------------|
| Row missing (rare, e.g. deleted by cleanup in between)   | `IdempotencyConflictException` → `409`; retry with the same key                       |
| Stored endpoint or request hash differs                  | `IdempotencyKeyMismatchException` → `422`; the key was reused for a different request |
| Same request                                             | The stored JSON is rebuilt into the response type → the original status and body      |

`isKeyConflict` recognizes the key conflict by its cause: Spring's `DataIntegrityViolationException`
wraps Hibernate's `ConstraintViolationException`, which carries the constraint name. Only
`uk_idempotency_keys_user_key` triggers a replay, so a different constraint (such as a second payment
for the same order) is never mistaken for a retry.


## 6.Server-side retry vs client retry

There are two kinds of retry, at two different layers. The server never asks the client to resend:
its own retry happens inside the same HTTP request.

|                       | Server-side retry (`OrderFacade.withRetry`)                                          | Client retry                                                                |
|-----------------------|--------------------------------------------------------------------------------------|-----------------------------------------------------------------------------|
| Started by            | The backend, automatically                                                           | The client (app, browser, gateway)                                          |
| Trigger               | A deadlock or lock timeout inside one request (`PessimisticLockingFailureException`) | No response: a timeout or dropped connection                                |
| HTTP requests         | Still one; the client is waiting on it                                               | A new request                                                               |
| Key                   | The same `IdempotencyRequest` the request already has                                | The same key, resent by the client                                          |
| Attempts              | Up to 3 in total, with backoff and jitter                                            | Decided by the client                                                       |
| Visible to the client | No: it sees one `201`, or `409` after 3 failed attempts                              | Yes                                                                         |
| Why it is safe        | The failed attempt rolled back its key row, so the next attempt claims the key again | The key: a replay if the first request committed, a fresh run if it did not |

**Server-side retry.** When two order transactions each wait for a lock the other holds, PostgreSQL
detects the deadlock and aborts one of them (SQLState `40P01`). The JDBC driver throws a
`PSQLException`, and Spring translates it into `PessimisticLockingFailureException`. The executor
does not catch it, so it reaches `withRetry`, which waits and tries again in a fresh transaction.
Only `OrderFacade` retries: payment locks a single order row, which cannot deadlock.

**Client retry.** The client resends with the same key. What happens depends on the first request:
if it committed, the stored response is replayed; if it failed or never committed, its key row was
rolled back with it, so the retry claims the key and runs; if it is still running, the retry waits
at the key `INSERT` and then follows one of the first two cases.

## 7. Telling a retry from a new order

Two identical requests can mean different things: a retry after a lost response, or a user who
really wants a second, identical order. Only the client knows which, so the client says so through
the key.

| Key    | Request                             | Meaning                                              | Server response                                                         |
|--------|-------------------------------------|------------------------------------------------------|-------------------------------------------------------------------------|
| Same   | Same                                | A retry of the same attempt                          | The stored response replayed (the original status and body, e.g. `201`) |
| New    | Same                                | The user wants a second, identical order             | A new order (`201`)                                                     |
| Same   | Different (body, endpoint or order) | A client bug: the key was reused for another request | `422 Unprocessable Content`                                             |

The request hash never deduplicates on its own: it only detects a key reused for different content.
A "different" request is anything that changes the fingerprint: another body, another endpoint
(create order vs checkout), or another order for a payment.

The server could try to guess instead, for example "an identical body within 10 seconds is a
duplicate". That would silently drop real repeat orders and still miss retries that arrive later,
which is why the `Idempotency-Key` header is required instead.

## 8. Checkout attempts on the client

The key belongs to a purchase attempt, not to a moment in time. From the click on "Place order"
until a definite answer arrives, every click, retry or resend uses the same key, whether the
attempts are one second or one minute apart.

| Moment                                                 | Key                                                                                                      | Why                                                                                                            |
|--------------------------------------------------------|----------------------------------------------------------------------------------------------------------|----------------------------------------------------------------------------------------------------------------|
| The user reaches the "Place order" step                | **Create** a new key (e.g. a UUID), kept in page state and often in `sessionStorage` to survive a reload | Starts a new attempt                                                                                           |
| Timeout, network error, `5xx`, or `409` "please retry" | **Keep** it and resend                                                                                   | The first request may have succeeded; the same key gets its result replayed instead of creating a second order |
| Success (`201`)                                        | **Replace** it before the next purchase                                                                  | That attempt is finished; the next purchase is a new attempt                                                   |
| The cart changes before resending                      | **Replace** it                                                                                           | It is a different order now; the old key with a new request would get a `422`                                  |
| A clear "no" (`400`, e.g. out of stock)                | Usually **replace** it, because the user changes something                                               | Resending the same key is still safe: nothing was stored for the failed attempt                                |

The same rules apply to payment: one key per payment attempt, reused on every retry of that attempt.

Disabling the button after the first click is good UX, but it is not a guarantee: reloads, second
tabs and automatic retries by browsers or gateways bypass it. The backend check is what protects
the order.

## 9. Request fingerprint

The server stores a fingerprint with each key: `request_hash`, a SHA-256 hash of what the request
asks for. It only matters when a key repeats: the same key with the same hash is a retry and gets
the stored response; the same key with a different hash (or endpoint) is a key reused for another
request and gets `422`.

| Endpoint                              | What is hashed                               | Why                                                           |
|---------------------------------------|----------------------------------------------|---------------------------------------------------------------|
| `POST /api/orders`                    | The request body (`CreateOrderRequest`)      | The body fully describes the order                            |
| `POST /api/orders/checkout`           | `Map.of()`, an empty request                 | There is no body, and the cart must not be hashed (see below) |
| `POST /api/orders/{orderId}/payments` | `PaymentFingerprint(orderId, paymentMethod)` | The order comes from the path, not the body                   |

**Checkout: never hash the cart.** A successful checkout empties the cart. If the fingerprint were
the cart, a retry after a lost response would hash an empty cart, get a different hash, and be
rejected with `422`, even though it is a genuine retry. Hashing an empty request keeps every
checkout's fingerprint the same, so the retry matches and the original order is replayed.

Since every checkout has the same fingerprint, the key alone identifies a checkout attempt. Keys are scoped to the authenticated user, so a replay can only return the same user's own earlier checkout.

**Payment: include the order.** If only the body (`{"paymentMethod":"CARD"}`) were hashed, a key
reused for a different order would match, and the server would replay the first order's payment as
the answer for the second. `PaymentFingerprint` is a record rather than a map because its fields
always serialize in the same order, so the same request always produces the same hash.

## 10. Failures roll back the key

The key is claimed inside `executeOnce`, in the same `@Transactional` method as the work. If the
work throws, the whole transaction rolls back, including the key row, so a failed request leaves
no key behind. Only successful responses are ever stored, and a replay always returns a success.

This matters for retries. If errors were stored with the key, a retry would replay the error
forever, even after its cause was gone: an order rejected as out of stock would stay rejected after
a restock. Because nothing is stored, a retry with the same key is evaluated again against the
current state. The same property lets `OrderFacade.withRetry` re-claim the key on each attempt.

Spring rolls back on runtime exceptions by default (not checked ones); every exception in this
flow is a runtime exception. The integration test
`submitPayment_whenPaymentAlreadyExists_returnsConflictWithoutStoringKey` checks that a failed
request leaves no key row.

## 11. Payment: dedup vs idempotency

Submitting a payment was already protected against duplicates before idempotency keys existed:

- the order row is locked (`getOrderByIdAndUserIdForUpdate`), so two submits for the same order run one after the other
- `validatePaymentDoesNotExist` rejects the second one
- the `uk_payments_order_id` unique constraint is the last line of defense

That is deduplication: a second payment can never be created. Idempotency adds the right response
for a retry.

|                                    | Without a key (dedup only)     | With an idempotency key             |
|------------------------------------|--------------------------------|-------------------------------------|
| Duplicate payment created?         | No                             | No                                  |
| A retry after a lost response gets | `409` "payment already exists" | The original `201` with the payment |

A new key for an order that already has a payment is a new attempt, so the dedup rules still apply
and it returns `409`. The same happens to a retry after its key expired: the key is gone, but the
one-payment-per-order rule is permanent, so it returns `409`, or `400` if the order is already paid.
The key improves the answer; the invariant guarantees correctness.

`PaymentFacade` has no retry loop. A deadlock needs two transactions each waiting for a lock the
other holds; submitting a payment takes a single lock (the order row), so a second request simply
waits its turn. A rare lock timeout is answered by the `409` handler, and the client can retry with
the same key.

## 12. Testing

Each layer is tested for its own job. Unit tests verify interactions with mocks; integration tests
verify state against real PostgreSQL (Testcontainers).

| Test                                             | Type           | What it proves                                                                                                                                                                                         |
|--------------------------------------------------|----------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `OrderControllerTest`, `PaymentControllerTest`   | Unit (MockMvc) | The header is required: missing, blank or too long → `400`, and the facade is never called. `409` and `422` map to the right responses                                                                 |
| `OrderFacadeTest`, `PaymentFacadeTest`           | Unit           | The right `IdempotencyRequest` is built; the payment fingerprint includes the `orderId` (different orders → different hashes, same input → identical requests); `OrderFacade` retries lock failures    |
| `RequestHasherTest`                              | Unit           | Same input → same hash; different input → different hash; output is 64-char hex                                                                                                                        |
| `IdempotencyExecutorTest`                        | Unit           | All seven routes: pass-through, replay, two rethrows, missing row → `409`, hash or endpoint mismatch → `422`                                                                                           |
| `IdempotencyKeyServiceImplTest`                  | Unit           | Claim → run → store the response; if the action throws, nothing is stored                                                                                                                              |
| `OrderIntegrationTest`, `PaymentIntegrationTest` | Integration    | A real replay (same `orderId`/`paymentId`, one row, stock reduced once); hash, endpoint and order mismatches → `422`; checkout replays even after the cart changed; a failed request leaves no key row |
| `OrderConcurrencyIntegrationTest`                | Integration    | 20 concurrent requests with one key → one order, and all 20 get the same `orderId`                                                                                                                     |

The service tests did not change: the services know nothing about idempotency keys.

Two things only the integration tests can prove: that `isKeyConflict` recognizes the error
PostgreSQL actually produces (the unit tests build that exception by hand), and that concurrent
requests wait on the unique index and replay.

## 13. Limitations

- **Keys are never cleaned up yet.** Today every key is kept forever: a retry replays even weeks
  later, but the `idempotency_keys` table grows without limit. The planned fix is a scheduled job
  that deletes keys older than 24 hours (`deleteOlderThan` already exists in the repository).
- **After that job exists, a request resent after 24 hours is processed as new.** For payments,
  the one-payment-per-order rule still prevents a double payment (the client gets `409` or `400`).
  For orders, it could create a second order; it stays unpaid, so no money moves. A client that got
  no answer should check its orders before resending after a long gap.
- **A rare `409` during cleanup.** If the job deletes a key between a retry's failed insert and
  its replay lookup, the retry gets `409` "please retry"; retrying again with the same key then
  processes it as new.