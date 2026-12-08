# E-commerce Platform API

A REST API for an online shop: products, carts, orders and payments, built with Spring Boot.
The focus is correctness under concurrent load: no overselling, no double cancels, no lost updates,
with every guarantee proven by integration tests against real PostgreSQL and Redis.

## Highlights

- **Concurrency-safe stock and orders:** atomic conditional updates, row locks, optimistic locking, deadlock-free lock ordering and bounded retry. See **[docs/concurrency.md](docs/concurrency.md)** for each bug, how it was reproduced and how it was fixed.
- **Database as the final authority:** schema managed by Flyway migrations, Hibernate in `validate` mode, unique and check constraints as a safety net.
- **Redis:** product caching with eviction after commit, and a token-bucket rate limiter implemented as a Lua script.
- **Security:** JWT authentication, role-based access (`ADMIN` / `CUSTOMER`), users can only access their own data.
- **Operations:** Docker multi-stage build, Docker Compose stack, health and metrics endpoints, correlation IDs in logs.
- **Tests:** 500+ unit and integration tests; concurrency tests run real parallel requests with Testcontainers.

## Tech stack

Java 24 · Spring Boot 4.1 (Web MVC, Data JPA, Security, Cache, Validation, Actuator) · PostgreSQL 18 · Flyway · Redis 7 · JWT · JUnit 6, Mockito, AssertJ, Testcontainers · Maven · Docker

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

| Area | Endpoints | Access                               |
|------|-----------|--------------------------------------|
| Auth | `POST /api/auth/register`, `POST /api/auth/login` | Public                               |
| Products | `GET /api/products`, `GET /api/products/{id}` | Public                               |
| | `POST /api/products`, `PUT`, `PATCH`, `DELETE /api/products/{id}` | Admin                                |
| Cart | `GET /api/cart`, `POST /api/cart/items`, `PATCH`/`DELETE /api/cart/items/{productId}`, `DELETE /api/cart` | Authenticated user (own cart only)   |
| Orders | `POST /api/orders`, `POST /api/orders/checkout`, `GET /api/orders`, `GET /api/orders/{id}`, `PATCH /api/orders/{id}/cancel` | Authenticated user (own orders only) |
| Payments | `POST`, `GET`, `PATCH /api/orders/{orderId}/payments`, `POST .../payments/confirm` | Authenticated user (own orders only) |
| Users | `GET`/`PUT`/`PATCH /api/users/{id}` | Owner or admin                       |
| | `GET /api/users`, `DELETE /api/users/{id}`, `POST /api/admin/users` | Admin                                |

Errors use one JSON format (`timestamp`, `status`, `error`, `message`, `uri`). Concurrency conflicts return `409 Conflict`.

**`POST .../payments/confirm`** simulates the payment provider's callback so the payment flow can be tested end to end. In production this would be a webhook from the provider, verified by its signature, not something a customer calls.

## Project structure

Organized by feature: `auth`, `product`, `cart`, `order`, `payment`, `user`, `admin`, `security`, plus `common` (caching, exceptions, logging, rate limiting).
Database migrations live in `src/main/resources/db/migration`.

## Limitation

Paid orders can't be canceled; that needs a refund flow.

Currently, if order is in pending payment, the stock is hold forever. Need to add time limit to cancel order if payment is  not made yet.