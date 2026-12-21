# Idempotency keys

# Request layers

For POSTs request that create resource like order and payment, the request will have to go through the layers:
`controller → facade → executor → executeOnce (@Transactional) → service`

When a client make the request to controller, controller will send the request to the facade where the facade will create the idempotency request with the generated Idempotency-Key from the client. 
Send that request to executor so that executor will decide if the request can be replayed or need to send request to the service.

The executor has to sit outside the service, because when we retry we want to create new transaction when calling the service

## When a retry arrives before the first request finishes

The retry waits at its `INSERT` into the idempotency table, because the first request's key row is not committed yet. What happens next depends on how the first request ends.

| First request | Retry's `INSERT` | What the client gets |
| --- | --- | --- |
| Commits | Fails with unique violation `23505` | The stored response, replayed (e.g. order #42) |
| Rolls back | Succeeds, because the key row is gone | A fresh run that creates the order itself |

A failed `INSERT` does not mean a failed request. It means the work was already done, so the server returns that earlier answer. From the client's side, the retry succeeds with the original result.

## How two requests overlap

The client's timeout and the server's work are not connected, so a retry can start while the first request is still running.

- **The client gives up too early.** A mobile app waits 5 seconds; the order takes 6 on the server (slow database, a row lock, a garbage-collection pause). The client retries, but the server doesn't know it gave up and keeps running the first request.
- **Double-clicks and two tabs.** The user clicks "Place order" twice within 200 ms, so both requests are in flight together.
- **Infrastructure retries.** Load balancers, API gateways and HTTP client libraries can retry on a dropped connection while the first attempt is still being processed.

## Client backoff and server guarantees

Good clients retry with backoff and jitter: wait a little, then longer, plus a random amount, and give up after a few tries. The `OrderFacade` uses the same idea on the server side. This reduces overlaps and avoids flooding a struggling server.

Waiting cannot guarantee the first request has finished. The client doesn't know how long the server needs, and not every client behaves well. The server stays correct for any timing through the unique constraint on the key and the wait at `INSERT`, without trusting the client.
