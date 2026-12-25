# Banking microservices

Run a simulated bank on your computer. You can open an account, follow a request across seven Java services, and see what happens when a customer retries a transfer while Kafka is offline. All balances are fictional and use Azerbaijani manat (AZN).

**First visit?** Start with the [quick start](#quick-start), then choose what you want to try.

| Goal | Where to go | What you will see |
| --- | --- | --- |
| Watch the services respond | [Run the traffic demo](#run-the-traffic-demo) | Five minutes of requests in Grafana |
| Make your own requests | [Open an account in Postman](#open-an-account-in-postman) | A customer profile and a zero-balance account |

[Architecture](#architecture) · [API reference](#api-reference) · [Development](#development) · [Troubleshooting](#troubleshooting)

## Quick start

You need **Docker with Compose v2**. On macOS or Windows, start Docker Desktop first. Docker builds the Java 21 applications for you. The first build downloads images and dependencies, so allow several minutes and check that you have free disk space.

Use fictional data on a trusted development machine. The demo uses local credentials, unencrypted internal traffic, and Mailpit to capture email.

### 1. Start the services

Open a terminal in the project folder containing `compose.yaml` and `pom.xml`. Run all commands in this guide from that folder.

```sh
docker compose -f compose.yaml -f compose.observability.yaml --profile stack up -d --build
```

This starts the banking services, databases, Kafka, Mailpit, and monitoring tools in the background. The applications may still be starting when the command finishes.

### 2. Check that the stack is ready

Open the [Banking dashboard](http://127.0.0.1:3000/d/banking) and wait for all seven service targets to report up. The charts may be empty until you make requests.

If you have a Unix shell, curl, and jq, you can also run the automated check.

```sh
./scripts/check-observability.sh
```

Look for `check_metrics passed`, `check_trace passed`, and `check_log passed`. The script sends an empty login request and expects HTTP 400. This gives you a trace to inspect without creating a user.

### 3. Find your API address

```sh
docker compose --profile stack port api-gateway 8080
```

Add `http://` to the printed address. For example, if you see `127.0.0.1:18081`, use `http://127.0.0.1:18081` as your Postman `baseUrl`. The gateway serves API requests. Open Grafana to see the dashboard.

### Stop and restart

When finished, stop the stack with the following command. It keeps the named volumes, including account data and the signing key.

```sh
docker compose -f compose.yaml -f compose.observability.yaml --profile stack down
```

Run the command in [step 1](#1-start-the-services) to start again.

## Run the traffic demo

With Docker running, double-click [Demo-Traffic.command](Demo-Traffic.command) on macOS or run it from a Bash terminal with curl, jq, and OpenSSL installed.

```sh
./Demo-Traffic.command
```

The script starts the monitored stack if needed. It opens Grafana on macOS and prints the dashboard URL on every platform. Watch the request rate change over five minutes. Press **Ctrl+C** to stop traffic early. The stack stays running.

| Terminal response | What happened |
| --- | --- |
| `200` or `201` | The script created or read a user, profile, or account, or fetched transaction history. |
| `403` on `/api/audit` | The demo customer tried to read an admin-only audit log. |
| `409` on `/transfers` | The customer tried to send 1 AZN from an empty account. |

Both errors are intentional. Each run leaves one fictional user, one profile, two empty accounts, and audit events. No transfer completes, so history stays empty and no receipt arrives.

**Follow one request.** Copy a trace ID from the terminal. In Grafana, open Explore, select Tempo, and search by that ID. You can also follow the trace link from a gateway log on the dashboard. The gateway returns the same ID in the `X-Trace-Id` response header.

[View the metrics, logs, and traces diagram](assets/observability.png)

## Open an account in Postman

1. Import the [standalone collection](postman/Banking-Standalone.postman_collection.json). Select **No environment** so another environment cannot override its variables.
2. Set the collection variable `baseUrl` to the [gateway address](#3-find-your-api-address) without a trailing slash.
3. Send the requests below in order. The collection saves the credentials, token, and IDs for you.

| Request | Expected result |
| --- | --- |
| **Register a new demo user** | `201`. The collection generates a username and password. |
| **Login** | `200`. The collection saves the access token. |
| **Create customer** | `201`. Your login now has a customer profile. |
| **Open CURRENT account** | `201`. The response includes the account ID. |
| **Get current account** | `200`. Check that `balance` is zero and `currency` is `AZN`. |

Only an admin can deposit funds.

## Architecture

The gateway is the entry point for banking requests. The services use Spring Boot 3.5, HTTP for immediate responses, and Kafka for work that can finish later.

![Banking services, databases, Kafka event routes, and monitoring tools](assets/banking-architecture.png)

| Module | Internal port | Responsibility | Storage |
| --- | --- | --- | --- |
| [api-gateway](api-gateway) | 8080 | Route requests and forward bearer tokens and idempotency keys | Stateless |
| [auth-service](auth-service) | 8081 | Register users, check passwords, sign JWTs and publish verification keys | PostgreSQL `auth_db` |
| [customer-service](customer-service) | 8082 | Manage profiles and ownership | PostgreSQL `customer_db` |
| [account-service](account-service) | 8083 | Own balances, lock accounts and record money movements | PostgreSQL `account_db` |
| [transaction-service](transaction-service) | 8084 | Handle payment requests, maintain history and publish completion events | PostgreSQL `transaction_db` |
| [audit-service](audit-service) | 8085 | Archive audit events and serve admin queries | JSON files |
| [notification-service](notification-service) | Kafka consumer | Track delivery and send receipts to Mailpit | H2 file |
| [banking-common](banking-common) | Library | Share DTOs, HTTP client setup, security, errors and event infrastructure | Loaded by services |

### How a transfer survives a retry

1. [Transaction Service](transaction-service/src/main/java/az/banking/transaction/service/TransactionService.java) forwards the transfer and its idempotency key to Account Service.
2. [PostingService](account-service/src/main/java/az/banking/account/posting/service/PostingService.java) locks both accounts in a consistent order. A matching retry returns the original payment. Reusing the key on the same source account with different payment details returns HTTP 409.
3. Account Service commits both balances, the payment record, and a pending event in one database transaction. The pending events form an **outbox** that survives a restart.
4. Transaction Service saves history from the HTTP response. If the response gets lost, [PostingListener](transaction-service/src/main/java/az/banking/transaction/PostingListener.java) can restore the same history entry from Kafka using the payment ID.
5. Notification Service queues the receipt. Audit Service archives audit events separately. Both may arrive after the balance changes.

[Transfer diagram](assets/transfer-flow.png) · [Recovery after a lost response](assets/kafka-recovery.png)

### Kafka events

| Topic | Producer | Consumer and effect |
| --- | --- | --- |
| `banking.postings.v1` | Account outbox relay | Transaction Service records history and publishes completion |
| `banking.transactions.completed.v1` | Transaction Service | Notification Service queues a receipt for delivery |
| `banking.audit.v1` | Audit relays | Audit Service archives the event for admin queries |

The broker runs at `kafka:29092` inside Compose. See [KafkaTopics](banking-common/src/main/java/az/banking/outbox/kafka/KafkaTopics.java) for topic definitions.

### Delivery recovery

Kafka listeners retry failed records up to three times at three-second intervals. Failed records go to the source topic with the suffix `-dlt`. Check these topics after outages, correct the underlying problem, and replay affected records to their original topic with their original IDs. Recovery waits for broker acknowledgement. Replay is manual.

The notification worker claims a receipt for 60 seconds before sending it. On retry it searches Mailpit for the transaction ID and matching subject. If Mailpit is unavailable the worker defers delivery. A cleared or expired Mailpit inbox cannot confirm a previous delivery, so SMTP duplicates remain possible.

## API reference

**If a payment times out, retry with the same body and idempotency key.** Use a fresh key for each new payment.

Send requests through the gateway. Use `Content-Type: application/json` for JSON bodies. Protected endpoints require `Authorization: Bearer <accessToken>`. Registration accepts usernames of 3–64 letters, digits, dots, underscores or hyphens and passwords of 12–72 printable ASCII characters.

| Method | Path | Purpose |
| --- | --- | --- |
| POST | `/auth/register` | Register with `username` and `password` |
| POST | `/auth/login` | Return an `accessToken` for valid credentials |
| POST | `/customers` | Create a profile with `displayName` |
| GET | `/customers/me` | Read the signed-in customer's profile |
| GET | `/customers/{customerId}` | Read an authorized profile |
| POST | `/accounts` | Supply `customerId` and `accountType` (`CURRENT` or `SAVINGS`) |
| GET | `/accounts/{accountId}` | Read an account and balance |
| GET | `/customers/{customerId}/accounts` | List a customer's accounts |
| PATCH | `/accounts/{accountId}/freeze` | Freeze an account as admin |
| PATCH | `/accounts/{accountId}/unfreeze` | Unfreeze an account as admin |
| POST | `/api/transactions/deposit` | Fund an account as admin |
| POST | `/api/transactions/withdraw` | Withdraw from an authorized account |
| POST | `/transfers` or `/api/transactions/transfer` | Move funds between accounts |
| GET | `/api/transactions/{transactionId}` | Read a transaction |
| GET | `/accounts/{accountId}/transactions` | Read account history, also available under `/api/accounts/{accountId}/transactions` |
| GET | `/api/audit?resourceId={id}` | Query the audit archive as admin |

Both history routes return a JSON array ordered by descending creation time and then transaction ID. Use `?page=0&size=50` for the first page. Pages start at zero, and sizes range from 1 to 100. New payments can shift later pages. Audit queries return up to 100 events using an in-memory index rebuilt from the archive on startup.

Payment requests require a nonblank `Idempotency-Key` of at most 128 characters. Use positive amounts with at most two decimal places. Replace the placeholders below with actual UUIDs.

**Deposit or withdrawal**

```json
{"accountId": "<account-uuid>", "amount": 100.00}
```

**Transfer**

```json
{
  "sourceAccountId": "<sender-account-uuid>",
  "destinationAccountId": "<recipient-account-uuid>",
  "amount": 25.00
}
```

## Development

Open the root [pom.xml](pom.xml) with JDK 21 and enable Lombok annotation processing. The repository includes the Maven wrapper. Use `mvnw.cmd` on Windows.

```sh
./mvnw test
```

Without `TEST_DB_URL`, the PostgreSQL-only tests are skipped. To focus on Transaction Service and its dependencies, run `./mvnw -pl transaction-service -am test`.

### Where to start reading

1. **Routing.** Follow a customer request through [GatewayController](api-gateway/src/main/java/az/gateway/GatewayController.java).
2. **Profiles.** Read [CustomerController](customer-service/src/main/java/az/banking/customer/controller/CustomerController.java), [CustomerService](customer-service/src/main/java/az/banking/customer/service/CustomerService.java) and [CustomerRepository](customer-service/src/main/java/az/banking/customer/repository/CustomerRepository.java) together.
3. **Accounts.** Follow [AccountService](account-service/src/main/java/az/banking/account/service/AccountService.java) into the customer HTTP client and the [Account](account-service/src/main/java/az/banking/account/model/Account.java) balance rules.
4. **Identity.** Trace [LoginController](auth-service/src/main/java/az/banking/security/LoginController.java) through [TokenService](auth-service/src/main/java/az/banking/security/TokenService.java). [ResourceSecurity](banking-common/src/main/java/az/platform/ResourceSecurity.java) uses the public keys from `/internal/jwks` to validate tokens.
5. **Payments.** Follow [TransactionService](transaction-service/src/main/java/az/banking/transaction/service/TransactionService.java) through AccountClient to [PostingController](account-service/src/main/java/az/banking/account/posting/controller/PostingController.java) and PostingService.
6. **Events.** Follow [PostingListener](transaction-service/src/main/java/az/banking/transaction/PostingListener.java) into [TransactionListener](notification-service/src/main/java/az/notifications/TransactionListener.java). Read [AuditArchive](audit-service/src/main/java/az/audit/AuditArchive.java) for the separate audit flow.

## Local configuration

The table shows defaults. To change a port, add a line such as `BANKING_PORT=18081` to `.env` in the project root and repeat the startup command. Exported variables take precedence. The demo and check scripts read numeric overrides from `.env`. Update Postman separately.

| Local address | What to use it for | Port override |
| --- | --- | --- |
| [127.0.0.1:8080](http://127.0.0.1:8080) | Gateway API base URL | `BANKING_PORT` |
| [127.0.0.1:8025](http://127.0.0.1:8025) | Mailpit inbox | `MAILPIT_PORT` |
| `127.0.0.1:1025` | Mailpit SMTP | `SMTP_PORT` |
| `127.0.0.1:9092` | Kafka broker for host tools | `KAFKA_PORT` |
| `127.0.0.1:55432` | Account PostgreSQL database | `POSTGRES_PORT` |
| [127.0.0.1:3000](http://127.0.0.1:3000) | Grafana dashboard | `GRAFANA_PORT` |
| [127.0.0.1:9090](http://127.0.0.1:9090/targets) | Prometheus targets | `PROMETHEUS_PORT` |

- Set `DEMO_DB_PASSWORD` and `GRAFANA_ADMIN_PASSWORD` before first startup to override the demo defaults. Changing the database password in `.env` later does not change existing PostgreSQL users.
- Auth Service stores its private signing key in the `auth-signing-key` volume. Protect this volume. If the key changes, sign in again.
- Keep credentials, exported tokens, logs, and traces private. Use Compose service names for calls between containers. Inside a container, `localhost` refers to that container.

## Troubleshooting

Start by checking container status and recent logs.

```sh
docker compose -f compose.yaml -f compose.observability.yaml --profile stack ps
docker compose -f compose.yaml -f compose.observability.yaml --profile stack logs --tail 80 api-gateway auth-service transaction-service account-service
```

| Symptom | What to check |
| --- | --- |
| Docker cannot start the stack | Confirm Docker is running with `docker info`. Check free disk space and port conflicts. |
| Only Kafka and Mailpit start | Include `--profile stack` in the startup command. |
| Grafana is empty | Wait for all seven targets, then run the [traffic demo](#run-the-traffic-demo). |
| Postman cannot connect | Compare `baseUrl` with the published gateway address. Check that all services have started. |
| HTTP 401 | Log in again and check the bearer token. |
| HTTP 403 | Check account ownership and role. Deposits, account freezes, and audit queries require admin access. |
| HTTP 409 on a transfer | Check the balance, account status, and whether the key was used with different payment details. |
| Balance changed but no receipt arrived | Check the Mailpit inbox, then inspect Kafka, Transaction Service, and Notification Service logs. |
