![CI](https://github.com/genesisNo04/EcommercePlatformProject/actions/workflows/ci.yml/badge.svg)

# E-commerce Platform API

A REST API for an online shop: products, carts, orders and payments, built with Spring Boot.
The focus is correctness under concurrent load: no overselling, no double cancels, no lost updates,
with every guarantee proven by integration tests against real PostgreSQL and Redis.

## Highlights

- **Concurrency-safe stock and orders:** atomic conditional updates, row locks, optimistic locking, deadlock-free lock ordering and bounded retry. See **[docs/concurrency.md](docs/concurrency.md)** for each bug, how it was reproduced and how it was fixed.
- **Idempotent POSTs:** clients can safely retry with an `Idempotency-Key` header. The key and a request fingerprint are claimed in the same transaction as the work, and a retry gets the stored response replayed. See **[docs/idempotency.md](docs/idempotency.md)**.
- **Database as the final authority:** schema managed by Flyway migrations, Hibernate in `validate` mode, unique and check constraints as a safety net.
- **Redis:** product caching with eviction after commit, and a token-bucket rate limiter implemented as a Lua script.
- **Security:** JWT authentication, role-based access (`ADMIN` / `CUSTOMER`), users can only access their own data.
- **Operations:** Docker multi-stage build, Docker Compose stack, health and metrics endpoints, correlation IDs in logs. CI/CD with GitHub Actions deploying to AWS ECS (see [CI/CD](#cicd)).
- **Tests:** 600+ unit and integration tests; concurrency tests run real parallel requests with Testcontainers.

## Tech stack

Java 24 · Spring Boot 4.1 (Web MVC, Data JPA, Security, Cache, Validation, Actuator) · PostgreSQL 18 · Flyway · Redis 7 · JWT · JUnit 6, Mockito, AssertJ, Testcontainers · Maven · Docker · GitHub Actions · AWS (ECS Fargate, ECR, RDS, SSM)

## Running locally

Requirements: Docker.

```bash
cp .env.example .env        # then fill in DB_USERNAME, DB_PASSWORD, JWT_SECRET
docker compose up --build
```

The API runs on `http://localhost:8080`. On startup, Flyway creates the database schema automatically.
Health check: `GET /actuator/health`.

## Running the tests

Requirements: JDK 24 and Docker (Testcontainers starts PostgreSQL and Redis).

```bash
./mvnw test
```

## API overview

| Area     | Endpoints                                                                                                                                                                        | Access                               |
|----------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|--------------------------------------|
| Auth     | `POST /api/auth/register`, `POST /api/auth/login`                                                                                                                                | Public                               |
| Products | `GET /api/products`, `GET /api/products/{id}`                                                                                                                                    | Public                               |
|          | `POST /api/products`, `PUT`, `PATCH`, `DELETE /api/products/{id}`                                                                                                                | Admin                                |
| Cart     | `GET /api/cart`, `POST /api/cart/items`, `PATCH`/`DELETE /api/cart/items/{productId}`, `DELETE /api/cart`                                                                        | Authenticated user (own cart only)   |
| Orders   | `POST /api/orders`¹, `POST /api/orders/checkout`¹, `GET /api/orders`, `GET /api/orders/{id}`, `PATCH /api/orders/{id}/cancel`   | Authenticated user (own orders only) |
| Payments | `POST`¹, `GET`, `PATCH /api/orders/{orderId}/payments`, `POST .../payments/confirm`                                                                     | Authenticated user (own orders only) |
| Users    | `GET`/`PUT`/`PATCH /api/users/{id}`                                                                                                                                              | Owner or admin                       |
|          | `GET /api/users`, `DELETE /api/users/{id}`, `POST /api/admin/users`                                                                                                              | Admin                                |

¹ Requires an `Idempotency-Key` header (see [Idempotency](#idempotency)).

Errors use one JSON format (`timestamp`, `status`, `error`, `message`, `uri`). 

Concurrency conflicts return `409 Conflict`; reusing an `Idempotency-Key` for a different request returns `422 Unprocessable Content`.

**`POST .../payments/confirm`** simulates the payment provider's callback so the payment flow can be tested end to end. In production this would be a webhook from the provider, verified by its signature, not something a customer calls.

## Idempotency

`POST /api/orders`, `POST /api/orders/checkout` and `POST /api/orders/{orderId}/payments`
require an `Idempotency-Key` header, so a client can safely retry after a timeout or a dropped connection.

**Rules for clients** 

- Generate a new key (for example a UUID) **once per attempt**, and send **the same key on every retry** of that attempt.
- If the request changes (the user edits the order, picks another payment method), use a **new** key.
- Keys are scoped to the user.

**Responses**

| Response | Meaning | What the client should do |
|----------|---------|---------------------------|
| Original status and body (e.g. `201`) | The same key and the same request were already processed: the stored response is replayed, nothing runs twice | Treat it as the result |
| `422 Unprocessable Content` | The key was already used for a **different** request (different body, endpoint or order) | Use a new key for the new request |
| `409 Conflict` | The request could not be completed | Retry with the **same** key |
| `400 Bad Request` | The header is missing, blank or longer than 255 characters | Send a valid key |

**Payments:** a new key for an order that already has a payment still returns `409`, because each order can have only one payment.

## Project structure

Organized by feature: `auth`, `product`, `cart`, `order`, `payment`, `user`, `admin`, `security`, plus `common` (caching, exceptions, idempotency, logging, rate limiting).
Database migrations live in `src/main/resources/db/migration`.

## CI/CD

The pipeline is one GitHub Actions workflow (`.github/workflows/ci.yml`) with two jobs.

**`build`** runs the full test suite and packages the app. It runs on every pull request to `master`,
and a passing build is required before a PR can be merged.

**`deploy`** runs after a merge to `master`, once `build` has passed again. It waits for manual
approval in the `production` environment, then:

1. Checks out the code
2. Gets temporary AWS credentials through OIDC by assuming an IAM role (no AWS keys are stored in GitHub)
3. Logs in to ECR
4. Builds the Docker image, tags it with the commit SHA, and pushes it to ECR
5. Writes the new image into the task definition (`AWSConfig/TaskDefinition.json`)
6. Registers it as a new revision, updates the ECS service, and waits until the new task is running

ECS replaces the old task with a rolling update. If the new task fails to start, the deployment
circuit breaker rolls back to the previous revision.

**Infrastructure:** ECS on Fargate (one task: the app and a Redis sidecar), RDS PostgreSQL, images in
ECR, secrets in SSM Parameter Store, logs in CloudWatch.

**Security:** the IAM role can only be assumed from this repository's `production` environment, and
can only push to one ECR repository and update one ECS service.

## Limitations

- Paid orders can't be canceled; that needs a refund flow.
- Stock for an order in `PENDING_PAYMENT` stays reserved until the order is paid or canceled. Unpaid orders should expire after a time limit and release their stock.
- Idempotency keys are not cleaned up yet (planned: a scheduled job deleting keys older than 24 hours).
- No load balancer: the task's public IP changes on every deployment. An Application Load Balancer would give a stable address.
- Redis runs as a sidecar in the same task, so the cache and rate limiter are per task. That's correct with one task; running several would need a shared Redis (e.g. ElastiCache).