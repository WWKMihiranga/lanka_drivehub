# notification-service

Delivers the SMS that the DriveHub core asks for. The first service extracted from the monolith
(Phase 3). Design, message contract and guarantees: [../docs/phase3-design.md](../docs/phase3-design.md).

- Java 21 · Spring Boot 4.1 · Spring AMQP (RabbitMQ) · JDBC · Flyway · MySQL 8.4
- Consumes `sms.requested` from queue `notification-service.sms` (bound to exchange `drivehub.notifications`)
- Owns database `notifications` (table `sms_message`); never reads the core's database

| Class | Job |
|---|---|
| `RabbitTopology` | Declares exchange, quorum queue, dead-letter queue, binding |
| `SmsRequestListener` | Intake: validates, stores once per `messageId` (idempotent), rejects bad messages to the DLQ |
| `SmsDispatcher` | Delivery: sends queued rows via `SmsGateway`, retries after 1/5/25 min, then `failed` |
| `SmsGateway.Log` | Stand-in provider: writes the SMS to the log (no SMS contract yet) |
| `DevInboxController` | `/api/v1/notifications/dev/inbox` (HTML) and `/messages` (JSON), with `drivehub.dev-tools=true` |

## Build and test

```bash
./mvnw verify                                        # needs Docker: real MySQL + RabbitMQ via Testcontainers
docker build -t drivehub/notification-service:0.2.0 .   # tag: see k8s/overlays/local/kustomization.yaml
```

Tests cover delivery, duplicate messages (stored and sent once), sign-in codes blanked after sending,
invalid messages ending up in the dead-letter queue, and the metric counters.

Metrics at `/actuator/prometheus` (Phase 4): `drivehub_sms_received_total`, `_delivered_total`,
`_retried_total`, `_failed_total`, `_duplicates_total`, `_rejected_total`, and the gauge `drivehub_sms_queued`.

## Configuration (environment variables)

| Variable | Example |
|---|---|
| `SPRING_DATASOURCE_URL` | `jdbc:mysql://mysql:3306/notifications?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true` |
| `SPRING_DATASOURCE_USERNAME` / `_PASSWORD` | `notification_svc` / from the Secret |
| `SPRING_RABBITMQ_HOST` / `_USERNAME` / `_PASSWORD` | `rabbitmq` / `drivehub` / from the Secret |
| `SPRING_PROFILES_ACTIVE` | `demo`: dev inbox on, sign-in codes kept visible |

It runs in Kubernetes only (`k8s/base/35-notification-service.yaml`); the Docker Compose stack still
uses the core's built-in sender (`drivehub.notifications.delivery=local`).
