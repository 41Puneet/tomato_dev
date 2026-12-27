# Tomato Live

Tomato Live is a Spring Boot modular monolith for restaurant orders, payment confirmation, Redis-backed rider location, asynchronous dispatch, and live order tracking.

## Architecture and stack

- Java 21, Spring Boot, Spring MVC and Spring Security/JWT
- PostgreSQL with Spring Data JPA and Flyway migrations
- Redis GEO for each rider's latest location and a Redis last-seen hash
- RabbitMQ plus a PostgreSQL outbox for asynchronous dispatch
- Server-Sent Events for order tracking and ETA updates
- Springdoc OpenAPI at `/docs` and `/v3/api-docs`

## Local setup

Requirements: Java 21, Maven, Docker Desktop, and Docker Compose.

```bash
docker compose up -d postgres redis rabbitmq
mvn clean compile
mvn test
mvn spring-boot:run
```

For the real PostgreSQL dispatch-concurrency suite, provide a PostgreSQL database
and run `TEST_POSTGRES_URL=jdbc:postgresql://127.0.0.1:55432/tomato_dispatch_test
TEST_POSTGRES_USERNAME=tomato TEST_POSTGRES_PASSWORD=tomato mvn test`. The suite
uses Surefire because this project explicitly includes `**/*IT.java`; it is not
silently delegated to Failsafe.

To run the complete stack, use `docker compose up --build`.

## Render deployment

Render does not run this local multi-container Compose stack as one deployment.
Create a Render Docker Web Service from this repository and use the repository
`Dockerfile`. Create Render PostgreSQL and Key Value resources, and use an
external RabbitMQ provider such as CloudAMQP; do not deploy the local database
containers to production. Render injects the variables from the dashboard at
runtime. The reference file [docker-compose.render.yml](docker-compose.render.yml)
shows the same application-only container configuration, and
[render.env.example](render.env.example) lists the variables without secrets.

Recommended Render settings:

- Runtime: Docker; Dockerfile: `Dockerfile`
- Health check: `/actuator/health`
- Port: `10000` (the app uses Render's `PORT` variable)
- Set all required variables in the Render dashboard or an Environment Group
- Keep `TOMATO_EVAL_ENABLED=false` unless the service is an isolated evaluator deployment

## Environment variables

| Variable | Default | Purpose |
|---|---|---|
| `SPRING_DATASOURCE_URL` | `jdbc:postgresql://127.0.0.1:5432/tomato_dev` | PostgreSQL JDBC URL |
| `SPRING_DATASOURCE_USERNAME` / `SPRING_DATASOURCE_PASSWORD` | `tomato` / `tomato` | Database credentials |
| `JWT_SECRET` | development key | Base64 JWT signing key; override in deployment |
| `JWT_EXPIRATION` | `3600000` | JWT lifetime in milliseconds |
| `SPRING_DATA_REDIS_HOST` / `SPRING_DATA_REDIS_PORT` | localhost / 6379 | Redis connection |
| `SPRING_RABBITMQ_HOST` / `SPRING_RABBITMQ_PORT` | localhost / 5672 | RabbitMQ connection |
| `PAYMENT_WEBHOOK_SECRET` | `whsec_aiopen_r2_test` | HMAC webhook secret |
| `PAYMENT_WEBHOOK_TOLERANCE_SECONDS` | `300` | Webhook timestamp tolerance |
| `TOMATO_EVAL_ENABLED` | `false` | Enables evaluation actor creation |
| `TOMATO_EVAL_MAX_ACTORS` | `500` | Maximum actors per evaluation request |
| `RIDER_LOCATION_OFFLINE_AFTER_SECONDS` | `60` | Logical offline threshold |

## API contracts

All protected endpoints use `Authorization: Bearer <JWT>`.

- `POST /api/orders` — requires `Idempotency-Key`; creates a `PENDING_PAYMENT` order from database menu prices.
- `GET /api/orders/{id}` — customer owner, restaurant owner, assigned rider, or admin.
- `POST /api/orders/{id}/status` — role-specific legal status transitions.
- `POST /api/riders/{id}/location` — rider's own location; validates latitude and longitude.
- `GET /api/riders/{id}/offers` — returns exactly `{ "offers": [{ "offer_id": "...", "order_id": "..." }] }`.
- `POST /api/riders/{id}/offers/{offerId}/accept` — rider's own pending offer.
- `POST /api/orders/{orderId}/payment` — initiates a payment using the server-calculated total.
- `POST /api/payments/webhook` — public transport endpoint protected by HMAC `X-Signature` verification.
- `GET /api/orders/{id}/track` — authorized SSE stream.
- `POST /api/eval/actors` — disabled unless `TOMATO_EVAL_ENABLED=true`; returns only `riders`, `restaurants`, and `customers`.
- `POST /api/support/ask` — authenticated, customer-scoped grounded support response.

Validation and domain failures use the common `ApiErrorResponse` format. Missing/invalid authentication is 401 and authorization failures are 403.

## Dispatch, Redis, and concurrency

When an order becomes `READY`, the transaction writes an `OrderReady` outbox event. The publisher sends it to RabbitMQ after commit. The dispatch consumer creates offers for nearby online riders. Redis stores only the latest rider coordinate in `tomato:riders:locations` and the server timestamp in `tomato:riders:last-seen`; no five-second GPS history is written to PostgreSQL. A rider is treated as offline when the last-seen timestamp is older than 60 seconds, even without cleanup.

Double assignment is prevented by PostgreSQL pessimistic locks on the order, rider, and offer rows, plus the unique `(order_id, rider_id)` offer constraint. Capacity is checked and incremented while the rider row is locked. The first valid concurrent acceptance wins; later acceptance is rejected.

## Payment webhook example

The signed message is `timestamp + "." + rawRequestBody`:

```bash
body='{"id":"evt_1","type":"payment.succeeded","data":{"order_id":"ORDER_UUID","amount":500.00}}'
timestamp=$(date +%s)
signature=$(printf '%s.%s' "$timestamp" "$body" | openssl dgst -sha256 -hmac "$PAYMENT_WEBHOOK_SECRET" -hex | sed 's/^.* //')
curl -X POST http://localhost:8080/api/payments/webhook \
  -H "Content-Type: application/json" \
  -H "X-Signature: t=$timestamp,v1=$signature" \
  --data "$body"
```

The webhook is accepted only when the signature, timestamp, event type, order, payment amount, and payment state all match. Success changes the order from `PENDING_PAYMENT` to `PLACED` and records an `OrderPaid` outbox event.

## SSE tracking example

```bash
curl -N -H "Authorization: Bearer $CUSTOMER_TOKEN" \
  http://localhost:8080/api/orders/ORDER_UUID/track
```

Events include `tracking.snapshot`, `order.status`, `rider.location`, `tracking.eta`, `tracking.completed`, and heartbeats. ETA is a conservative estimate based on Haversine distance, configured average speed, and a buffer; it is not guaranteed.

## Evaluation actors

Set `TOMATO_EVAL_ENABLED=true` only in an evaluation environment, then call `POST /api/eval/actors` with counts, a coordinate, and `rider_capacity`. The response contains JWTs for persisted actors. Repeating the same request deterministically reuses the same actor batch.

## Grounded support limitation

No external AI provider is configured in this project. `/api/support/ask` therefore uses a safe deterministic fallback grounded in the authenticated customer's database order and Redis rider location. It does not invent status, coordinates, ETA, or delay causes. Full provider/tool-calling integration remains unverified and intentionally incomplete.

## Walkthrough answers

1. Double assignment is prevented with PostgreSQL row locks, capacity checks inside the transaction, and database uniqueness constraints.
2. An acceptance after the configured 30-second offer timeout is rejected, the offer is marked expired, and dispatch may create the next eligible offer.
3. Location writes scale because each ping overwrites one Redis GEO member and one last-seen hash field. PostgreSQL is not written for every ping, and Redis GEO supports nearby-rider queries.

## Verification limitations

The four PostgreSQL dispatch-concurrency tests were executed against PostgreSQL
16 in a Docker container with separate threads and transactions: all four passed.
The live RabbitMQ path was also verified end to end: the durable direct exchange
`tomato.dispatch`, queue `tomato.dispatch.order-ready`, and `order.ready` binding
were present; the outbox publisher waited for broker confirmation; the consumer
created one offer; and duplicate delivery did not create another offer.
No external AI provider is configured; support remains the grounded deterministic
fallback described above.
