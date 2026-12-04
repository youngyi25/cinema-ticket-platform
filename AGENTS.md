# Cinema Graduation Project Memory

## Project Goal

This repository is the implementation base for a graduation project. The final
deliverable must support a reproducible demonstration, a traceable experiment,
and a written thesis. Do not optimize for feature count at the expense of a
complete, defensible workflow.

## Architecture Constraints

- Keep the backend as one Spring Boot application deployed as one JAR.
- Treat the existing Maven modules as a modular monolith, not microservices.
- Do not add Spring Cloud, Nacos, Gateway, Feign, service discovery, or a
  separate administration backend unless the thesis scope explicitly changes.
- Use local MySQL 8 for persistent business data and local Redis for seat
  bitmaps, distributed locking, and order timeout support.
- Keep H2 available for isolated tests or a zero-dependency local smoke test.
- Serve the production-oriented frontend as static files from Spring Boot so
  the browser and API share one origin.

## Frontend Direction

- Use native HTML, CSS, and JavaScript. Do not introduce Vue, React, npm, Vite,
  or a Node build step for the graduation-project frontend.
- Build two role-based experiences in one frontend:
  - User side: browse movies and sessions, choose seats, create orders, use a
    clearly labelled mock payment, view tickets, refund, and change tickets.
  - Admin side: manage movies, halls, schedules, orders, refunds, and
    reconciliation views.
- Keep the user and admin areas visually distinct but use one shared application
  shell and one backend.
- Enforce role permissions on the server. Hiding admin links in the browser is
  not an authorization mechanism.
- Prefer a lightweight Session login with `USER` and `ADMIN` roles. Do not add
  JWT, OAuth2, or complex identity-provider integration unless requirements
  change.
- The technical showcase in `showcase/index.html` is not a business frontend.
  Keep it separate from the usable booking and administration interface.

## Required User Workflow

The minimum demonstrable user flow is:

1. Log in.
2. Browse movies and showtimes.
3. Open a seat map.
4. Select available seats and create an order.
5. Complete the explicitly labelled mock payment.
6. View the resulting ticket.
7. Cancel an unpaid order or refund a paid order.

The seat map must distinguish available, selected, locked, and sold seats.

## Required Admin Workflow

The minimum demonstrable admin flow is:

1. View operational summary data.
2. Create or edit a movie.
3. Create a hall and a schedule.
4. Publish or stop a schedule.
5. View orders and refund status.
6. Trigger a reconciliation or repair action when applicable.

Creating a schedule must reject hall/time conflicts and initialize the seat
state needed by the user booking flow.

## API Direction

- Keep REST response envelopes consistent with the existing `Result<T>` type.
- Separate public, user, and admin routes. Suggested prefixes:
  - `/api/auth/**`
  - `/api/movies/**`
  - `/api/sessions/**`
  - `/api/orders/**`
  - `/api/admin/**`
- Preserve existing domain routes during incremental migration instead of
  performing an unrelated wholesale rename.
- Never trust `memberId` or role information supplied by the browser. Resolve
  identity from the authenticated session.

## Reliability Requirements

Do not describe the following as solved until automated tests prove them:

- Payment callbacks must be replay-safe and able to resume order/ticket
  processing after a partial failure.
- Bitmap rebuild must not expose seats when the rebuild fails.
- Timeout cancellation and refund flows must have a durable compensation path
  when Redis seat release fails.
- Order idempotency must use the same key scope in Redis and MySQL.
- Change-ticket flows must not depend solely on an in-process delay message.

Treat reconciliation findings as actionable incidents, not only dashboard
counts.

## Testing Requirements

- Unit-test business state transitions, pricing, idempotency, seat occupancy,
  and failure recovery.
- Add API integration tests for lock, pay, cancel, refund, and change flows.
- Keep the existing E2E scripts runnable when MySQL and Redis are available.
- Produce reproducible concurrency results before making performance claims.
- A successful compilation with only utility tests is not evidence that the
  business flows are adequately tested.

## Data And Security

- Do not commit local test accounts, passwords, tokens, or production
  credentials.
- Use environment variables or a local, untracked configuration file for
  database credentials.
- Store passwords with BCrypt if account login is added.
- New tables must use:

```sql
ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci
```

- Existing tables do not need forced migration, but all new character columns
  must follow the `utf8mb4_general_ci` rule.

## Scope Guardrails

- The LLM branch described in `毕设实施规划.md` is only a plan. Do not claim it
  exists or include it in the final title unless a real implementation and
  experiment are completed.
- Payment is a mock flow. Label it clearly and do not claim real channel
  integration, signature verification, or asynchronous refund notifications.
- Prefer completing the booking, administration, testing, and thesis evidence
  before adding secondary modules such as coupons, memberships, or analytics.

## Current Demo

`showcase/cinema-demo.html` is a frontend-only interaction prototype. It uses
browser data to demonstrate the intended user and admin journeys. It is not
evidence that the Spring Boot APIs are already integrated.
