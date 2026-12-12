# Online Auction Platform — Backend API

A backend-only REST and WebSocket (STOMP) API for an online auction platform, built with Kotlin and Spring Boot. Focuses on concurrency safety, deadlock-free balance management, transactional real-time updates, and role-based security.

---

## Key Features & Engineering Highlights

* Concurrency-Safe Bidding & Deadlock-Free Escrow
  * All write paths that mutate an auction or user balance (`placeBid`, `closeAuction`, `cancelAuction`, `deleteAuction`, `deleteBid`, `deposit`) use pessimistic write locks (`PESSIMISTIC_WRITE`).
  * Deterministic Lock Ordering: Transactions always lock the `Auction` row first, followed by any `User` rows in ascending `UUID` order, preventing circular wait deadlocks.
  * Funds are held in escrow when a bid is placed, automatically refunded when outbid (or when an auction ends below reserve / is deleted by an admin), and settled to the seller upon auction closure.
  * Entities also carry a `@Version` column with a global `409 Conflict` fallback handler for optimistic locking collisions.
* Transactional Real-Time Updates (WebSocket / STOMP)
  * Live bid updates and auction closure events are published via Spring's `ApplicationEventPublisher` and broadcast only in `@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)` listeners (`BidEventListener`, `AuctionEventListener`). Subscribers don't receive phantom events from rolled-back transactions.
* Automated Auction Lifecycle
  * `AuctionCloserScheduler` periodically scans for expired `ACTIVE` auctions (default every 5 seconds, configurable via `auction.scheduler.close-interval-ms`) and closes each one in an isolated `Propagation.REQUIRES_NEW` transaction so a single failure cannot block other closures.
* Security & Privacy
  * Stateless JWT authentication for both HTTP (`JwtAuthenticationFilter`) and STOMP `CONNECT` frames (`AuthChannelInterceptor`).
  * Role-based access control (`ROLE_USER`, `ROLE_ADMIN`) via `@EnableMethodSecurity`.
  * Immediate account deactivation enforcement across HTTP, login, and new WebSocket connections.
* Structured Error Handling
  * Layered `@RestControllerAdvice` handlers (`BiddingExceptionHandler`, `AuthExceptionHandler`, `AuctionExceptionHandler`, `GlobalExceptionHandler`) return consistent `ErrorResponse` JSON payloads without leaking internal stack traces or raw exception messages on `500` errors.

---

## Tech Stack

* Language & Framework: Kotlin, Spring Boot (Web, Security, Data JPA, Validation, WebSocket)
* Database: PostgreSQL 16 (via Docker Compose)
* Auth: JJWT (HMAC-SHA), BCrypt password hashing
* Messaging: STOMP over SockJS
* Testing: JUnit 5, Spring `@SpringBootTest` (`RestTestClient` & `WebSocketStompClient`), Postman Collection (`springAuction.json`)

---

## Project Structure

Organized package-by-feature under `hu.bme.student.auction.auction_platform`:

```text
├── admin/      # Admin moderation endpoints & service (user deactivation, auction/bid deletion)
├── auction/    # Auction entity, lifecycle service, scheduler, AFTER_COMMIT event listener, exception handler
├── bidding/    # Bid entity, escrow bidding service, AFTER_COMMIT event listener, exception handler
├── common/     # Shared ErrorResponse, BaseExceptionHandler, GlobalExceptionHandler, ResourceNotFoundException
├── config/     # SecurityConfig, WebSocketConfig, AuthChannelInterceptor, CORS/JWT properties, LocalDataSeeder
└── user/       # User entity (UserDetails), JWT filter/service, auth & profile/deposit endpoints
```

---

## Getting Started

### Prerequisites

* JDK 21 (or 17+)
* Docker & Docker Compose

### 1. Start PostgreSQL

```bash
docker compose up -d
```

This starts a PostgreSQL 16 container on port `5432` (`auction_db` / `auction_user` / `auction_password`).

### 2. Run the Application

```bash
./gradlew bootRun
```

The API will be available at `http://localhost:8080`.

### Environment Variables

All defaults in `application.properties` can be overridden via environment variables:

| Variable | Default | Description |
| :--- | :--- | :--- |
| `SPRING_DATASOURCE_URL` | `jdbc:postgresql://localhost:5432/auction_db` | PostgreSQL JDBC URL |
| `SPRING_DATASOURCE_USERNAME` | `auction_user` | Database username |
| `SPRING_DATASOURCE_PASSWORD` | `auction_password` | Database password |
| `JWT_SECRET` | *(local dev fallback)* | Base64-encoded HMAC-SHA secret key |
| `JWT_EXPIRATION_MS` | `86400000` | JWT validity in milliseconds (24h) |
| `APP_CORS_ALLOWED_ORIGINS` | `http://localhost:*,http://127.0.0.1:*` | Comma-separated allowed origin patterns |
| `SPRING_PROFILES_ACTIVE` | `local` | Active Spring profile (`local`/`dev` enables data seeding) |

### Local Seeded Accounts (`local` / `dev` profiles)

When the database is empty, `LocalDataSeeder` populates sample auctions, bids, and four accounts (all using password `Password123!`):

| Email | Role | Starting Balance |
| :--- | :--- | :--- |
| `seller@example.com` | `ROLE_USER` | `500.00` |
| `bob@example.com` | `ROLE_USER` | `2500.00` |
| `charlie@example.com` | `ROLE_USER` | `4000.00` |
| `admin@example.com` | `ROLE_ADMIN` | `0.00` |

---

## REST API Reference

Base URL: `/api/v1`

### Authentication

| Method | Endpoint | Auth | Description |
| :--- | :--- | :--- | :--- |
| `POST` | `/auth/register` | Public | Register a new `ROLE_USER` account and receive a JWT |
| `POST` | `/auth/login` | Public | Authenticate with email & password and receive a JWT |

### Users

| Method | Endpoint | Auth | Description |
| :--- | :--- | :--- | :--- |
| `GET` | `/users/me` | Authenticated | Get the current user's profile and balance |
| `POST` | `/users/me/balance/deposit` | Authenticated | Top up the current user's balance (`{ "amount": 500.00 }`) |
| `GET` | `/users/me/bids` | Authenticated | Paginated list of bids placed by the current user |

### Auctions

| Method | Endpoint | Auth | Description |
| :--- | :--- | :--- | :--- |
| `GET` | `/auctions` | Public | Paginated list of `ACTIVE` auctions (default sorted by `endTime ASC`) |
| `GET` | `/auctions/{id}` | Public | Get details of a specific auction |
| `GET` | `/auctions/seller/{sellerId}` | Public | Paginated list of auctions created by a seller |
| `GET` | `/auctions/won` | Authenticated | Paginated list of auctions won by the current user |
| `POST` | `/auctions` | Authenticated | Create a new auction (`reservePrice` must be $\ge$ `startingPrice`) |
| `PATCH` | `/auctions/{id}/cancel` | Seller only | Cancel an `ACTIVE` auction that has no bids yet |

### Bidding

| Method | Endpoint | Auth | Description |
| :--- | :--- | :--- | :--- |
| `POST` | `/auctions/{auctionId}/bids` | Authenticated | Place a bid (must meet minimum increment; holds funds in escrow) |
| `GET` | `/auctions/{auctionId}/bids` | Public | Paginated bid history for an auction (newest first) |

### Admin (`ROLE_ADMIN` required)

| Method | Endpoint | Auth | Description |
| :--- | :--- | :--- | :--- |
| `PATCH` | `/admin/users/{id}/deactivate` | Admin | Deactivate a user account  |
| `DELETE` | `/admin/auctions/{id}` | Admin | Delete an auction and its bids (refunds active highest bidder) |
| `DELETE` | `/admin/bids/{id}` | Admin | Delete a bid, recalculate `currentHighestBid`, and reconcile escrow |

---

## WebSocket (STOMP) API

* Endpoint: `/ws` (SockJS enabled)
* Authentication: Pass `Authorization: Bearer <jwt>` (or `Auth-Token`) as a native STOMP header on the `CONNECT` frame. Unauthenticated or deactivated users are rejected.

### Subscribable Topics

| Topic | Payload | Trigger |
| :--- | :--- | :--- |
| `/topic/auctions/{auctionId}/bids` | `BidBroadcastPayload` (`auctionId`, `newHighestBid`, `highestBidderId`, `bidId`, `timestamp`) | After a new bid commits |
| `/topic/auctions/{auctionId}/status` | `AuctionClosedBroadcastPayload` (`auctionId`, `status`, `finalPrice`, `winnerId`, `reserveMet`, `closedAt`) | After an auction ends or is cancelled |

---

## Testing

### Integration Tests

Run the full `@SpringBootTest` suite (requires the local PostgreSQL container to be running):

```bash
./gradlew test
```

Included test suites:
* `AuctionAndBiddingIntegrationTest` — Full auction lifecycle, self-bid rejection, outbidding, and winner persistence.
* `AuctionWebSocketIntegrationTest` — Authenticated STOMP/SockJS subscription receiving `AFTER_COMMIT` closure broadcasts.
* `AdminIntegrationTest` — Admin bid deletion with highest-bid recalculation, auction deletion, and user deactivation blocking both existing JWTs and logins.

### Postman Collection

Import `springAuction.json` into Postman and run the collection against a running local instance (`http://localhost:8080`). It covers authentication, validation errors, auction CRUD/cancellation, bidding rules, admin moderation, and CORS preflight checks.