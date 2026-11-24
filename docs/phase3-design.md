# Phase 3 design: extracting notification-service

Status: implemented (2026-11-24). Scope decided after reading the code, not from the module list.

## 1. Which module to extract, and which not

A module is a good first extraction when other modules only **hand it work** and don't need an
answer back inside their own transaction. Measured in the code:

| Candidate | How the rest of the app uses it | Verdict |
|---|---|---|
| **notifications** (sending) | `Notifier.sms(...)` writes a row to `notification_outbox` in the caller's transaction; a dispatcher sends it **later**. Nobody waits for delivery. | **Extract the sending part.** The outbox is already the right seam |
| identity | Sign-in publishes `PhoneVerified` **synchronously inside the sign-in transaction**; learners links the student and grants the STUDENT role in that same transaction, so the token issued a moment later contains it. Enrolment, learners and portal call `Memberships` directly. 7 foreign keys point at `user_account`. | **Not now.** Splitting it turns one DB transaction into a distributed one (saga, compensations) |
| platform, catalogue, ... | Read synchronously by enrolment/notifications on every request (plans, licence rules) | Not worth it: every request would gain a network hop and a new failure mode |
| A separate API-gateway service (Spring Cloud Gateway) | Traefik + Gateway API (Phase 2) already route by path to Services | **Dropped from the plan.** The HTTPRoute *is* our API gateway; a second one adds a hop and nothing else |

Rule of thumb: **extract along asynchronous boundaries first.** Synchronous, transactional coupling is
the strongest signal that two things belong in the same service.

## 2. What stays, what moves

```
 BEFORE (one process)                         AFTER
 ────────────────────                         ─────
 drivehub-api                                 drivehub-api ("core")                    notification-service
   Notifier.sms()                               Notifier.sms()  (unchanged)
     render template                              render template
     opt-out / allowance rules                    opt-out / allowance rules
     INSERT notification_outbox ─┐                INSERT notification_outbox ─┐
   OutboxDispatcher ◀────────────┘              OutboxRelay ◀────────────────┘
     SmsGateway.deliver()                         publish ──▶ RabbitMQ ──▶ SmsRequestListener
     retries 1/5/25 min                           mark row 'sent'          INSERT sms_message (idempotent)
                                                  (= handed over)          SmsDispatcher: SmsGateway.deliver()
                                                                           retries 1/5/25 min, delivery log
                                                                           dev inbox (/api/v1/notifications/dev/inbox)
```

Stays in core, on purpose: template rendering and the opt-out / plan-allowance rules. They read
students, schools and plans; moving them would make notification-service call back into core
for every message (the "distributed monolith" we want to avoid).

Moves: delivery. Talking to an SMS provider, retries with back-off, the delivery log and the inbox.
That is the part that changes when a provider is contracted, and that you'd want to scale or restart
separately.

## 3. Strangler toggle

`drivehub.notifications.delivery`:

| Value | Who sends | Used by |
|---|---|---|
| `local` (default) | the old in-process `OutboxDispatcher` | tests, `./mvnw spring-boot:run`, Docker Compose |
| `broker` | `OutboxRelay` → RabbitMQ → notification-service | Kubernetes |

Rollback = flip the ConfigMap value back to `local` and restart the backend. No code change, nothing lost:
rows not yet relayed are still `queued` and the local dispatcher sends them.

## 4. The message contract

Exchange `drivehub.notifications` (topic, durable), routing key `sms.requested`. The core owns the exchange;
notification-service owns its queue `notification-service.sms` (durable, dead-letters to
`notification-service.sms.dlq`).

```json
{
  "messageId": "0193...uuid",          // = notification_outbox.id; the consumer's idempotency key
  "phone": "+94771000001",
  "text": "Lanka Drive Academy: your sign-in code is 246810",
  "template": "auth.otp",
  "locale": "en",
  "kind": "transactional",
  "schoolId": "18b8...uuid or null",
  "requestedAt": "2026-11-24T12:00:00Z"
}
```

AMQP properties: `messageId` (same id), `contentType: application/json`, persistent delivery mode.
Contract rule: fields may be **added**, never renamed or removed. A consumer ignores unknown fields.

## 5. Delivery guarantees, and why each step is there

| Problem | Solution |
|---|---|
| *Dual write*: "save the booking, then publish" can lose the message if the process dies in between | **Transactional outbox**: the message is a row in the same DB transaction as the booking; a relay publishes afterwards |
| The relay dies after publishing but before marking the row: the message is published again | Accepted (**at-least-once**). The consumer stores `messageId` with a unique key; a duplicate is acknowledged and ignored (**idempotent consumer**) |
| RabbitMQ accepted the TCP write but lost the message | **Publisher confirms**: the row is marked only after the broker confirms it stored the message |
| No queue is bound yet (notification-service never started): the broker silently drops the message | Published as **mandatory**; a returned message counts as a failure, so the row stays `queued` and is retried |
| RabbitMQ is down | Rows stay `queued` in the core DB; the relay retries every poll. **The core keeps serving**: the RabbitMQ health check is not part of readiness |
| notification-service is down | Messages wait in the durable queue |
| A message can't be parsed (bug, wrong contract) | Rejected without requeue → dead-letter queue, for a human to inspect. One bad message doesn't block the rest |
| The SMS provider fails | notification-service retries after 1, 5, 25 min, then marks `failed` (same policy as before) |

## 6. Data ownership

| Database | Owner | Holds |
|---|---|---|
| `drivehub` | core | everything as before, including `notification_outbox` (now a *transactional outbox*) |
| `notifications` | notification-service | `sms_message`: delivery log, attempts, status |

Both databases live on the same MySQL server (schema-per-service). Ownership is enforced by **credentials**:
user `notification_svc` can only touch `notifications`. No service reads another's tables. On AWS
this maps to one RDS instance with two databases, or two instances later, without code changes.

In broker mode an outbox row's `sent` means *handed over to notification-service*; the real delivery
status lives in `notifications.sms_message`.

## 7. Verified on the kind cluster

| Scenario | Result |
|---|---|
| Sign-in code requested at the gateway | Relayed 76 ms after it was queued; one of the 2 consumers delivered it |
| notification-service scaled to 0, code requested | API 202; message waited in the queue (`ready=1, consumers=0`); delivered when the pods came back |
| RabbitMQ scaled to 0, code requested | API 202, backend stayed Ready; outbox row `queued` with `relay: Connection refused`; relayed and delivered after the broker returned; consumers reconnected without restarts |
| Each service's DB user against the other's database | `Access denied` both ways |
| Toggle set to `local`, then back to `broker` | Works with no code change. **During each rollout the old and new pods overlap for a few seconds**, and either may take a given row (SKIP LOCKED: exactly one). A message queued in that window can go out by the old path. Safe here because both paths deliver; if it weren't, use `strategy: Recreate` for that one deploy |
| Tests | core 142/142 (140 in local mode + 2 relay tests against real RabbitMQ); notification-service 4/4 |

A bug the relay tests caught before it shipped: unroutable messages were first detected with a plain
`ReturnsCallback`. It runs on another thread and sometimes arrived **after** the confirm, so a message
nobody could receive was marked sent. That's a race: it passed alone and failed when run with the other
tests. Fixed with correlated confirms, where Spring AMQP guarantees the "returned" flag is set before
the confirm completes.

## 8. Deferred, with reasons

- **identity-service**: see section 1. Revisit only with a clear need (another app sharing the sign-in, say).
- **Delivery-status events back to core** (`sms.delivered` / `sms.failed`): only needed if a core
  screen must show delivery status. Nothing does today.
- **Removing the local dispatcher**: kept as the rollback path until the broker path has run for a while.
