# SuperMarket

SuperMarket is an electronics storefront with a searchable catalog, stock management, a shopping cart, and checkout receipts in Indian rupees. The Angular UI talks to a Spring Cloud Gateway. The product, inventory, and cart and billing services each use a separate PostgreSQL database.

## Prerequisites

- JDK 21 and Maven
- Node.js 22.12+ within the 22.x series, or Node.js 24.x, with npm
- Docker with the Compose plugin
- Bash and curl for the commands below

## Run locally

Clone the repository and run the commands from its root.

```bash
git clone https://github.com/ashmit2704/supermarket-microservices.git
cd supermarket-microservices
```

### 1. Start PostgreSQL

Choose a password for local development. Use the same credentials in each backend terminal and in the terminal where you run Docker Compose. If you reuse an existing PostgreSQL volume, use the credentials from when it was first initialized.

```bash
export DB_USERNAME=supermarket_dev
read -rsp 'Local PostgreSQL password: ' DB_PASSWORD
echo
export DB_PASSWORD
docker compose -f infra/docker-compose.yml up -d --wait postgres
```

Compose creates `product_db`, `inventory_db`, and `billing_db` on first initialization. Flyway applies each service's schema migrations at startup.

### 2. Start the backend

Export the database credentials from step 1 in each backend terminal. In the gateway terminal, also export the service URLs.

```bash
export PRODUCT_SERVICE_URL=http://127.0.0.1:8081
export INVENTORY_SERVICE_URL=http://127.0.0.1:8082
export BILLING_SERVICE_URL=http://127.0.0.1:8083
```

Run each command in its own terminal from the repository root and leave it running.

```bash
mvn -pl product-service org.springframework.boot:spring-boot-maven-plugin:3.3.4:run
mvn -pl inventory-service org.springframework.boot:spring-boot-maven-plugin:3.3.4:run
mvn -pl cart-billing-service org.springframework.boot:spring-boot-maven-plugin:3.3.4:run
mvn -pl api-gateway org.springframework.boot:spring-boot-maven-plugin:3.3.4:run
```

Check that the catalog API responds through the gateway.

```bash
curl -fsS http://127.0.0.1:8080/api/v1/products
```

### 3. Start the storefront

From another terminal at the repository root, install the UI dependencies and start Angular.

```bash
npm --prefix supermarket-ui ci
npm --prefix supermarket-ui start -- --host 127.0.0.1
```

Open [the storefront](http://127.0.0.1:4200). In **Admin**, create an active product and add stock for it. In **Shop**, add the product to your cart and check out. The cart shows the receipt after checkout. The default development configuration gives the browser a local customer ID and enables Admin without sign-in.

| Component | Local port |
| --- | --- |
| Angular storefront | 4200 |
| API gateway | 8080 |
| Product service | 8081 |
| Inventory service | 8082 |
| Cart and billing service | 8083 |
| PostgreSQL | 5432 |

### GitHub Codespaces

Follow the same database and backend steps. Replace the Angular start command with the one below, then open the private forwarded port **4200** from the Codespaces **Ports** tab. Angular proxies storefront API calls to the gateway on the Codespace's loopback interface.

```bash
npm --prefix supermarket-ui start -- --configuration codespaces --host 127.0.0.1
```

### Stop the application

Press Ctrl+C in the Angular and backend terminals. From the terminal with the database credentials, stop PostgreSQL. The volume retains your data for the next run.

```bash
docker compose -f infra/docker-compose.yml down
```

## Run verification

With PostgreSQL running and the local database credentials exported, run the backend integration tests, UI tests, and both UI builds from the repository root.

```bash
RUN_POSTGRES_TESTS=true mvn -B -ntp verify
npm --prefix supermarket-ui test
npm --prefix supermarket-ui run build
npm --prefix supermarket-ui run build -- --configuration shared
```

Use a local development database for the integration tests. GitHub Actions also covers checkout recovery and the shared HTTPS sign-in flow. [Verification workflow](.github/workflows/verify.yml)

## Shared deployment

Set `SPRING_PROFILES_ACTIVE=shared` for all four Java services and build Angular with `--configuration shared`. Serve the storefront and gateway from the same HTTPS origin. Forward `/api/v1/**`, `/oauth2/**`, `/login`, `/login/**`, and `/logout` to the gateway, and serve Angular's entry point for storefront navigation. Have the trusted reverse proxy replace client-supplied forwarded headers with its own values and keep downstream services private.

- Set `OIDC_ISSUER_URI`, `OIDC_CLIENT_ID`, `OIDC_CLIENT_SECRET`, and `OIDC_ADMIN_GROUP` on the gateway. Register `https://<your-host>/login/oauth2/code/supermarket` with your identity provider and include the administrator group in the ID token's `groups` claim.
- Set the same `INVENTORY_OPERATION_TOKEN` of at least 32 non-whitespace characters on billing and inventory.
- Give each database service separate runtime and Flyway logins. Configure `*_DB_USERNAME`, `*_DB_PASSWORD`, `*_FLYWAY_USERNAME`, and `*_FLYWAY_PASSWORD` with the corresponding `PRODUCT`, `INVENTORY`, or `BILLING` prefix. Set `*_DB_URL` when PostgreSQL is on another host. Run the provisioning script as each database's owner with the matching `psql -v runtime_role=… -v migration_role=…` arguments. For a new database, rerun it after Flyway creates its history table to revoke the runtime role's default privileges on that table. [Database provisioning script](infra/provision-service-db.sql)

The shared verification script shows how to exercise the full setup with disposable PostgreSQL and Keycloak instances. [Shared verification script](infra/verify-shared.sh)
