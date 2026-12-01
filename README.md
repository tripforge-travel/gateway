# gateway

The public TripForge API (Edge team). Every call except login carries a bearer token; the gateway checks it
with `auth` (`POST /tokens/verify`) on every call, then routes the request to the owning service. Java 21,
Spring Boot 3.3.5 (Spring MVC + `RestClient` on the JDK HTTP client).

## API

| Public endpoint | Token | Routed to |
|---|---|---|
| `POST /api/v1/login` | no | `auth` `POST /login` |
| `POST /api/v1/logout` | yes | `auth` `POST /logout` (token forwarded) |
| `POST /api/v1/search` | yes | `search` `POST /search` |
| `POST /api/v1/bookings` | yes | `booking` `POST /bookings` |
| `GET /api/v1/bookings/{id}` | yes | `booking` `GET /bookings/{id}` |
| `GET /api/v1/me` | yes | `customer` `GET /customers/{customerId}` |
| `PUT /api/v1/me` | yes | `customer` `PUT /customers/{customerId}` |
| `GET /api/v1/me/trips` | yes | `itinerary` `GET /trips?customerId={customerId}` |
| `GET /api/v1/me/loyalty` | yes | `loyalty` `GET /accounts/{customerId}` |

- `customerId` always comes from the verified token, never from the client. It is sent downstream as the
  `X-Customer-Id` header, and for search and booking also set as `customerId` in the JSON body.
- Passed through from the client: `Accept`, `Accept-Language`, `Idempotency-Key`. Trace context
  (`traceparent`) is propagated by the OpenTelemetry agent.
- Downstream answers (status, body, `Content-Type`, `Location`, ...) are returned unchanged.
- Gateway's own errors are `application/problem+json`:
  - `401` no/invalid token
  - `503` auth could not be asked (down, 5xx, timeout)
  - `502` a downstream service is unreachable
  - `504` a downstream service timed out

## Configuration

| Property | Env var | Default |
|---|---|---|
| `gateway.services.auth` | `AUTH_URL` | `http://localhost:8081` |
| `gateway.services.search` | `SEARCH_URL` | `http://localhost:8082` |
| `gateway.services.booking` | `BOOKING_URL` | `http://localhost:8083` |
| `gateway.services.customer` | `CUSTOMER_URL` | `http://localhost:8084` |
| `gateway.services.itinerary` | `ITINERARY_URL` | `http://localhost:8085` |
| `gateway.services.loyalty` | `LOYALTY_URL` | `http://localhost:8086` |
| `gateway.client.connect-timeout` | | `2s` |
| `gateway.client.read-timeout` | | `10s` (search, booking, customer, itinerary, loyalty) |
| `gateway.client.auth-read-timeout` | | `2s` (token check) |

No datastore, no secrets. Deploy values: `deploy/values.yaml` (common), `deploy/values-perf.yaml` (perf).

## Operations

- Port 8080 for the API and Actuator: `/actuator/health/{liveness,readiness}`, `/actuator/info` (git commit),
  `/actuator/env`, `/actuator/prometheus` (`http_server_requests` and `http_client_requests` with histograms).
  Readiness includes `auth` (auth's own `/actuator/health`): without auth no public call but login can be served.
- JSON logs on stdout (logstash encoder); `trace_id`/`span_id` come from the OpenTelemetry agent's MDC.

## Build

```
mvn -B -ntp verify   # with a JDK 21 as JAVA_HOME; -> target/app.jar
```
