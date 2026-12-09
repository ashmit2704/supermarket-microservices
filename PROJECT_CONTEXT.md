# PROJECT_CONTEXT.md — SuperMarket (Electronics & Accessories Online Mart)

> **Purpose:** Complete technical handoff document for migrating development of the **SuperMarket** full-stack microservices application to another AI coding agent with direct access to the existing codebase in Google Cloud Shell Editor.
> **Security Note:** All database credentials, usernames, passwords, and confidential details have been intentionally excluded and replaced with environment variable placeholders (`${DB_USERNAME}`, `${DB_PASSWORD}`).

---

## 1. Project Overview & Business Objectives

**SuperMarket** is an online electronics and accessories retail platform built to demonstrate an industrial-grade, scalable **Java Spring Boot + PostgreSQL microservices** backend paired with a minimal, strictly monochrome **Angular** frontend.

### Business Objectives (Confirmed)
- **Admin Inventory Management:** Enable Admins to create, read, update, and delete (`GET`, `POST`, `PUT`, `DELETE`) electronics products and manage live stock availability.
- **Customer Shopping & Cart Flow:** Enable Customers (Users) to browse electronics devices and accessories priced in **Indian Rupees (`INR` / `₹`)**, add items to their cart, adjust quantities within live stock limits, and complete billing.
- **Transactional Billing & Concurrency Safety:** During checkout, calculate bills using authoritative server-side prices and atomically deduct purchased quantities from inventory without allowing overselling or negative stock.
- **Database Governance:** Enforce clear separation between **DDL** (managed strictly via versioned Flyway SQL scripts) and **DML** (executed at runtime via Spring Data JPA).

### Domain Evolution (Historical Context)
- The project initially started as a conceptual supermarket grocery CRUD mock (`GROCERIES` & `STOCKS`, priced in USD `$`).
- The user subsequently pivoted the domain to **Electronics Devices & Accessories** priced exclusively in **INR (`₹`)**, while keeping the application/brand name **SuperMarket**.

---

## 2. Complete Functional & Non-Functional Requirements

### Functional Requirements (Confirmed)
- **FR-1 — Separate User & Admin Dashboards:** Provide separate **User Dashboard** and **Admin Dashboard** views. Products added, edited, or deleted by Admins must immediately reflect in the User Dashboard.
- **FR-2 — Electronics Catalog & INR Pricing:** All catalog products are electronics devices and accessories (e.g., Audio, Peripherals, Accessories, Power, Monitors, Storage) priced exclusively in **Indian Rupees (`INR` / `₹`)**.
- **FR-3 — Catalog Browsing & Filtering:** Users can browse paginated products, search by product name or SKU, and filter by category.
- **FR-4 — Inline Quantity Stepper:** Clicking **"Add to Cart"** for the first time on a product card must replace that button with inline **`-` / quantity / `+`** controls bounded by live available stock. Decrementing to `0` restores the **"Add to Cart"** button.
- **FR-5 — Top-Right Cart Trigger & Slide-Over Overlay:** The cart must **not** be pinned beside the product grid. A **Cart** button sits in the top-right header; clicking it opens a **right-side slide-over drawer over a translucent overlay backdrop**.
- **FR-6 — Cart & Atomic Billing:** Inside the cart drawer, users can adjust item quantities, remove items, clear the cart, and trigger checkout. Checkout calculates the exact total, deducts stock availability, records an immutable order receipt with price snapshots, and clears the cart.
- **FR-7 — Admin CRUD Operations:** Admins can perform `GET`, `POST`, `PUT`, and `DELETE` operations on catalog items and stock quantities.

### Non-Functional Requirements
- **NFR-1 — Minimal Monochrome UI (Confirmed):** Minimalist, **strictly monochrome ("no colors")**, professional-looking user interface.
- **NFR-2 — Industrial Folder Structure (Confirmed):** Production-grade multi-service Maven repository for the Spring Boot backend and feature-based industrial folder structure for the Angular frontend, maintained inside **Google Cloud Shell Editor**.
- **NFR-3 — Concurrency & Data Integrity (Confirmed / Architectural Standard):** Prevent race conditions and negative inventory under concurrent checkouts using JPA Optimistic Locking (`@Version`) and PostgreSQL `CHECK (available_quantity >= 0)` constraints.
- **NFR-4 — Financial Precision (Architectural Standard):** Use `BigDecimal` in Java, `NUMERIC(10, 2)` in PostgreSQL, and integer paise arithmetic in frontend calculations—never floating-point (`float`/`double`).
- **NFR-5 — Idempotent Billing (Architectural Standard):** Require an `Idempotency-Key` header (unique UUID) on `POST /checkout` to prevent duplicate billing or double stock deduction from double-clicks or network retries.
- **NFR-6 — Scalability Roadmap (Planned / Assumed):** Pagination (`Pageable`) on all `GET` list endpoints, HikariCP connection pooling, Redis caching for read-heavy catalog reads and ephemeral carts, and asynchronous event publishing (Kafka/RabbitMQ/Spring Events) for post-billing side effects (PDF invoices, emails, low-stock alerts).

---

## 3. Technology Stack & Dependency Versions

### Backend (Implemented in `pom.xml`)
- **Language:** Java (`21` declared in `<java.version>21</java.version>`; note: exact Cloud Shell JDK version was not printed, though `mvn clean compile` succeeded).
- **Build Tool:** Apache Maven (multi-module workspace with root aggregator `pom.xml`).
- **Framework:** Spring Boot `3.3.4` (`org.springframework.boot:spring-boot-starter-parent`).
- **API Gateway:** Spring Cloud `2023.0.3` (`spring-cloud-starter-gateway`, reactive Netty).
- **Web, Persistence & Validation:**
  - `spring-boot-starter-web`
  - `spring-boot-starter-data-jpa` (includes Hibernate `6.5.3.Final`)
  - `spring-boot-starter-validation` (Jakarta Bean Validation)
- **Database & Migrations:**
  - PostgreSQL `16-alpine` (Docker Compose on port `5432`)
  - `org.postgresql:postgresql` (runtime scope)
  - `org.flywaydb:flyway-core` & `org.flywaydb:flyway-database-postgresql`
- **Boilerplate Reduction:** `org.projectlombok:lombok` (`optional=true`).

### Frontend (Planned vs. Prototype)
- **Target Framework (Confirmed):** Angular (standalone components, Signals, `HttpClient`, functional `HttpInterceptorFn`).
- **Current State:** The Angular CLI workspace lives at `supermarket-ui`. The original handoff described a standalone HTML/CSS/JS prototype. See [PROGRESS.md](PROGRESS.md) for current verification status.

### Infrastructure & Environment
- **IDE / Workspace:** Google Cloud Shell + Cloud Shell Editor.
- **Containerization:** Docker & Docker Compose (`infra/docker-compose.yml`).

---

## 4. System Architecture & Microservices

The backend uses a **Database-per-Service Microservices Architecture** behind a single Spring Cloud Gateway entrypoint:

```text
Angular Frontend (Planned) / curl
              |
       HTTP (Port 8080)
              v
   +---------------------+
   |     api-gateway     |  (Spring Cloud Gateway -- Single Entrypoint)
   +----------+----------+
   +----------+----------------------+
   | /api/v1/ | /api/v1/             | /api/v1/
   | products | stocks               | carts
   v          v                      v
+----------+ +--------------+ +----------------------+
| product- | |  inventory-  | | cart-billing-service |
| service  | |   service    | |     (Port 8083)      |
|  (8081)  | |    (8082)    | +----------+-----------+
+----+-----+ +------+-------+            |
     |              |<-- Planned HTTP ---+ (RestClient:
     |              |    price lookup + stock deduct)
     v              v                    v
[product_db]  [inventory_db]       [billing_db]
      (Single PostgreSQL 16 Container, Port 5432)
```

| Microservice | Port | Database | Core Responsibility |
| :--- | :--- | :--- | :--- |
| `api-gateway` | `8080` | None | Single entrypoint; routes `/api/v1/products/**`, `/api/v1/stocks/**`, and `/api/v1/carts/**` to downstream services. |
| `product-service` | `8081` | `product_db` | Read-heavy electronics catalog CRUD (SKU, name, category, INR price). |
| `inventory-service` | `8082` | `inventory_db` | Write-heavy stock tracking and concurrency-safe deduction (`@Version`). |
| `cart-billing-service` | `8083` | `billing_db` | Customer carts, checkout orchestration, idempotency, and immutable INR order receipts. |

---

## 5. Directory Structure & Responsibilities

### Backend (`~/supermarket-microservices/`)
```text
supermarket-microservices/
├── pom.xml                                              # Root Maven multi-module aggregator (packaging: pom)
├── infra/
│   ├── docker-compose.yml                               # PostgreSQL 16 container definition
│   └── init-databases.sql                               # Creates product_db, inventory_db, billing_db
├── api-gateway/
│   ├── pom.xml                                          # Spring Cloud Gateway dependencies
│   └── src/main/
│       ├── java/com/supermarket/gateway/
│       │   └── ApiGatewayApplication.java               # @SpringBootApplication entrypoint
│       └── resources/application.yml                    # Gateway route predicates & env var URIs
├── product-service/
│   ├── pom.xml
│   └── src/main/
│       ├── java/com/supermarket/product/
│       │   ├── ProductServiceApplication.java           # Entrypoint
│       │   ├── controller/ProductController.java        # REST CRUD endpoints (/api/v1/products)
│       │   ├── dto/ProductDtos.java                     # ProductUpsertDto, ProductResponseDto (records)
│       │   ├── entity/Product.java                      # JPA @Entity mapped to products
│       │   ├── repository/ProductRepository.java        # JpaRepository + existsBySkuIgnoreCase
│       │   └── service/ProductService.java              # @Transactional catalog business logic
│       └── resources/
│           ├── application.yml                          # Port 8081, product_db, Flyway, ddl-auto: validate
│           └── db/migration/V1__create_products.sql     # Flyway DDL
├── inventory-service/
│   ├── pom.xml
│   └── src/main/
│       ├── java/com/supermarket/inventory/
│       │   ├── InventoryServiceApplication.java         # Entrypoint
│       │   ├── controller/StockController.java          # POST /api/v1/stocks/deduct
│       │   ├── dto/StockDtos.java                       # StockDeductItem, StockUpsertDto, StockResponseDto
│       │   ├── entity/Stock.java                        # JPA @Entity with @Version optimistic locking
│       │   ├── repository/StockRepository.java          # JpaRepository + findByProductId
│       │   └── service/StockService.java                # @Transactional deductBatch()
│       └── resources/
│           ├── application.yml                          # Port 8082, inventory_db, Flyway, ddl-auto: validate
│           └── db/migration/V1__create_stocks.sql       # Flyway DDL
└── cart-billing-service/
    ├── pom.xml
    └── src/main/
        ├── java/com/supermarket/billing/
        │   ├── CartBillingServiceApplication.java       # Entrypoint
        │   ├── client/                                  # Empty -- reserved for ProductClient & InventoryClient
        │   ├── controller/                              # Empty -- reserved for CartBillingController
        │   ├── dto/BillingDtos.java                     # CartItemRequest, OrderLineDto, OrderReceiptDto
        │   ├── entity/
        │   │   ├── Order.java                           # @OneToMany parent entity (orders)
        │   │   └── OrderItem.java                       # @ManyToOne child entity (order_items)
        │   ├── repository/                              # Empty -- reserved for CartItemRepository & OrderRepository
        │   └── service/CheckoutService.java             # Stubbed orchestrator (throws UnsupportedOperationException)
        └── resources/
            ├── application.yml                          # Port 8083, billing_db, Flyway, ddl-auto: validate
            └── db/migration/V1__create_orders.sql       # Flyway DDL
```

### Angular frontend workspace
```text
supermarket-ui/src/
├── environments/environment.ts
├── main.ts
├── styles.css
└── app/
    ├── app.component.ts
    ├── core/             (HTTP API, checkout interceptor, cart Signals and INR utilities)
    └── features/
        ├── catalog/      (User dashboard and inline stepper)
        ├── cart/         (Right-side cart dialog and receipt)
        └── inventory/    (Admin dashboard for catalog and stock)
```

---

## 6. Database Schemas, Entities & Relationships

All schemas are governed strictly by **Flyway** (`spring.jpa.hibernate.ddl-auto: validate`).

### 1. `product_db` (`V1__create_products.sql`)
- **Table `products`:**
  - `id` `BIGSERIAL PRIMARY KEY`
  - `sku` `VARCHAR(64) NOT NULL UNIQUE`
  - `name` `VARCHAR(160) NOT NULL`
  - `category` `VARCHAR(64) NOT NULL` (Indexed: `idx_products_category`)
  - `unit_price` `NUMERIC(10, 2) NOT NULL CHECK (unit_price > 0)`
  - `currency` `CHAR(3) NOT NULL DEFAULT 'INR'`
  - `is_active` `BOOLEAN NOT NULL DEFAULT TRUE`
  - `created_at` `TIMESTAMPTZ NOT NULL DEFAULT NOW()`
  - `updated_at` `TIMESTAMPTZ NOT NULL DEFAULT NOW()`
- **Entity (`Product.java`):**
  - Maps `unitPrice` to `BigDecimal(precision=10, scale=2)`.
  - Requires `@JdbcTypeCode(SqlTypes.CHAR)` and `@Column(nullable = false, length = 3, columnDefinition = "CHAR(3)")` on `currency` so Hibernate 6 validates cleanly against PostgreSQL `bpchar`.

### 2. `inventory_db` (`V1__create_stocks.sql`)
- **Table `stocks`:**
  - `id` `BIGSERIAL PRIMARY KEY`
  - `product_id` `BIGINT NOT NULL UNIQUE` (Logical reference to `product_db.products.id`; Indexed: `idx_stocks_product_id`)
  - `sku` `VARCHAR(64) NOT NULL UNIQUE`
  - `available_quantity` `INT NOT NULL CHECK (available_quantity >= 0)`
  - `version` `INT NOT NULL DEFAULT 0`
  - `updated_at` `TIMESTAMPTZ NOT NULL DEFAULT NOW()`
- **Entity (`Stock.java`):**
  - Annotates `version` with `@Version` for JPA optimistic concurrency locking.

### 3. `billing_db` (`V1__create_orders.sql`)
- **Table `cart_items`** *(JPA entity not yet created)*:
  - `id` `BIGSERIAL PRIMARY KEY`, `customer_id` `VARCHAR(64) NOT NULL`, `product_id` `BIGINT NOT NULL`, `quantity` `INT NOT NULL CHECK (quantity > 0)`, `UNIQUE (customer_id, product_id)`
- **Table `orders` (`Order.java`):**
  - `id` `BIGSERIAL PRIMARY KEY`, `order_number` `VARCHAR(32) NOT NULL UNIQUE`, `customer_id` `VARCHAR(64) NOT NULL`, `idempotency_key` `VARCHAR(64) NOT NULL UNIQUE`, `total_inr` `NUMERIC(10, 2) NOT NULL`, `created_at` `TIMESTAMPTZ NOT NULL DEFAULT NOW()`
  - Relationship: `@OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)` -> `List<OrderItem> items`
- **Table `order_items` (`OrderItem.java`):**
  - `id` `BIGSERIAL PRIMARY KEY`, `order_id` `BIGINT NOT NULL REFERENCES orders(id) ON DELETE CASCADE`, `product_id` `BIGINT NOT NULL`, `sku` `VARCHAR(64) NOT NULL`, `quantity` `INT NOT NULL`, `unit_price` `NUMERIC(10, 2) NOT NULL` (price snapshot at checkout)
  - Relationship: `@ManyToOne(fetch = FetchType.LAZY)` `@JoinColumn(name = "order_id", nullable = false)` -> `Order order`

---

## 7. API Endpoints & Expected Request/Response Formats

All client requests route through `api-gateway` on port `8080`.

### Implemented Endpoints

#### `product-service` (`/api/v1/products`)
- **`GET /api/v1/products?page=0&size=20`** -> `200 OK`
  - Returns Spring Data `Page<ProductResponseDto>`.
- **`POST /api/v1/products`** -> `201 Created`
  - Request (`ProductUpsertDto`):
    ```json
    {
      "sku": "AUD-ANC-01",
      "name": "Wireless Noise-Canceling Headphones",
      "category": "Audio",
      "unitPrice": 8999.00
    }
    ```
  - Response (`ProductResponseDto`):
    ```json
    {
      "id": 1,
      "sku": "AUD-ANC-01",
      "name": "Wireless Noise-Canceling Headphones",
      "category": "Audio",
      "unitPrice": 8999.00,
      "currency": "INR",
      "isActive": true
    }
    ```
- **`PUT /api/v1/products/{id}`** -> `200 OK` (Accepts `ProductUpsertDto`, returns `ProductResponseDto`).
- **`DELETE /api/v1/products/{id}`** -> `204 No Content`.

#### `inventory-service` (`/api/v1/stocks`)
- **`POST /api/v1/stocks/deduct`** -> `204 No Content`
  - Request (`List<StockDeductItem>`):
    ```json
    [
      { "productId": 1, "quantity": 2 }
    ]
    ```

#### P1 Catalog and Inventory additions

- `GET /api/v1/products/{id}` returns the authoritative product and INR price. The product list accepts `search` for a case-insensitive name or SKU substring and `category` for a case-insensitive exact match.
- `GET /api/v1/stocks` and `GET /api/v1/stocks/{productId}` return stock availability and version. Product and stock lists accept `page` (default 0) and `size` (default 20, maximum 100).
- `POST /api/v1/stocks` initializes stock and returns 201. `PUT /api/v1/stocks` sets the absolute quantity, creating a stock row if needed, and returns 200. Both take `productId`, `sku` and `availableQuantity`. On PUT, send the version from the most recent read to reject stale admin edits with 409. Omitting the version requests an unconditional quantity change subject to concurrent-write conflict detection.
- `DELETE /api/v1/stocks/{productId}` removes the stock row and returns 204. Product and stock deletion are separate admin actions. Use product ID as the shared identity and treat the product catalog as the authority for SKU and price. Synchronize changes to the stock row's SKU explicitly when the catalog SKU changes.
- Product and stock return problem documents for validation, missing resources, and write conflicts. Repeated product IDs in a deduction batch consume the combined quantity within the same transaction.

#### P1 Cart API

- `GET /api/v1/carts/{customerId}` returns `{customerId, items: [{productId, quantity}]}`, with an empty list for a new cart.
- `POST /api/v1/carts/{customerId}/items` accepts `{productId, quantity}` and adds that quantity to the existing line. It returns the updated line with HTTP 200.
- `PUT /api/v1/carts/{customerId}/items/{productId}` accepts `{quantity}` and sets the existing line to that quantity. It returns the updated line with HTTP 200.
- `DELETE /api/v1/carts/{customerId}/items/{productId}` removes a line. `DELETE /api/v1/carts/{customerId}/items` clears the cart. Both return HTTP 204 on success.
- Add and update require positive quantities and validate active products and live inventory. A shortage or concurrent line edit returns HTTP 409. An unavailable upstream service returns HTTP 503. Cart quantities do not reserve stock. Deleting or clearing items works even if the product or inventory service is unavailable.

#### P1 Checkout API

- **`cart-billing-service`:**
  - `POST /api/v1/carts/{customerId}/checkout` (Header: `Idempotency-Key: <UUID>`) -> `200 OK` returning `OrderReceiptDto`:
    ```json
    {
      "orderNumber": "ORD-1001",
      "createdAt": "2026-12-08T06:15:00Z",
      "totalInr": 17998.00,
      "lines": [
        {
          "sku": "AUD-ANC-01",
          "name": "Wireless Noise-Canceling Headphones",
          "quantity": 2,
          "unitPriceInr": 8999.00,
          "lineTotalInr": 17998.00
        }
      ]
    }
    ```

---

## 8. Inter-Service Communication

- **Protocol:** Synchronous HTTP/REST with JSON payloads. Microservices **never** access each other's databases directly.
- **Gateway Routing (Implemented):** `api-gateway` routes incoming requests via environment variables (`PRODUCT_SERVICE_URL`, `INVENTORY_SERVICE_URL`, `BILLING_SERVICE_URL`).
- **Cart availability calls (implemented):** `ShoppingClient` uses `RestClient` for product and stock lookups, with a 2-second connect timeout and a 3-second read timeout. Billing reads `PRODUCT_SERVICE_URL` and `INVENTORY_SERVICE_URL`, defaulting to localhost ports 8081 and 8082.
- **Checkout calls:** Billing saves an order and line snapshot as `PENDING`, then calls inventory outside its database transaction. Inventory records the result of `PUT /internal/v1/stock-operations/{operationId}` in the same transaction as stock changes. Its operation ID is the checkout UUID. Repeating the same request returns the stored result, and changing the items for that operation ID returns 409. The internal route sits outside the gateway's stock route.
- **Recovery:** Retry checkout with the same key after a timeout, an ambiguous 5xx response, or a lost response. Billing uses the original snapshot and replays the inventory operation if needed. On success, it completes the receipt and clears the purchased cart in a single transaction. On a confirmed stock rejection it returns 409, keeps the cart and releases it for edits. Use a new key for a new attempt after a confirmed rejection. While checkout is pending, cart writes and a different checkout key return 409. Reads remain available. There is no scheduled recovery worker. Recovery requires resubmitting the original key. An attempt that exceeded the total range or failed product validation before saving can be retried after the cart is corrected.

---

## 9. Business Logic & Validation Rules

- **SKU Normalization & Uniqueness:** SKUs are trimmed and converted to uppercase before saving; case-insensitive duplicates are rejected.
- **Jakarta Bean Validation Rules:**
  - `ProductUpsertDto`: `@NotBlank` on `sku` (`max=64`), `name` (`max=160`), `category` (`max=64`); `@NotNull @DecimalMin("0.01")` on `unitPrice`.
  - `StockDeductItem`: `@NotNull productId`, `@NotNull @Min(1) quantity`.
  - `StockUpsertDto`: `@NotNull productId`, `@NotBlank @Size(max=64) sku`, `@NotNull @Min(0) availableQuantity`.
  - `CartItemRequest`: `@NotNull productId`, `@NotNull @Min(1) quantity`.
- **Server-Side Price Authority:** Never trust prices or totals submitted from the frontend. `cart-billing-service` must always fetch current INR prices from `product-service` during checkout.
- **Atomic Stock Deduction:** `StockService.deductBatch` runs inside `@Transactional`; if any item has `availableQuantity < requestedQuantity`, an exception triggers full transaction rollback. `@Version` blocks concurrent overselling.
- **Immutable Order Snapshots:** `order_items` persists the `unit_price` at checkout time so future price changes never mutate historical receipts.
- **Idempotent Checkout:** `orders.idempotency_key` is unique and scoped to its owner when read. A completed retry returns the saved receipt. Keep the UUID for retries of the same purchase. Checkout records names, SKUs, quantities and unit prices. A completed receipt never reads live catalog data.

---

## 10. Features Already Implemented

### Confirmed Completed in Cloud Shell
- Multi-module Maven repository (`supermarket-microservices/pom.xml` + 4 service modules) compiling cleanly (`mvn clean compile` -> **`BUILD SUCCESS`**).
- Docker Compose PostgreSQL 16 setup (`infra/docker-compose.yml`, `infra/init-databases.sql`) creating `product_db`, `inventory_db`, and `billing_db`.
- **`product-service`:** `pom.xml`, `application.yml`, `V1__create_products.sql`, `ProductServiceApplication.java`, `Product.java`, `ProductDtos.java`, `ProductRepository.java`, `ProductService.java`, `ProductController.java`.
- **`inventory-service`:** `pom.xml`, `application.yml`, `V1__create_stocks.sql`, `InventoryServiceApplication.java`, `Stock.java`, `StockDtos.java`, `StockRepository.java`, `StockService.java`, `StockController.java`.
- **`cart-billing-service`:** `pom.xml`, `application.yml`, `V1__create_orders.sql`, `CartBillingServiceApplication.java`, `Order.java`, `OrderItem.java`, `BillingDtos.java`, `CheckoutService.java` (stub).
- **`api-gateway`:** `pom.xml`, `ApiGatewayApplication.java`, `application.yml`.

### Completed as Interactive Prototype Only (Not Angular CLI Yet)
- Minimal monochrome HTML/CSS/JS prototype validating Electronics catalog in INR (`₹`), separate User & Admin dashboards, inline `- / qty / +` stepper replacing "Add to Cart", and top-right Cart button with slide-over overlay drawer.

---

## 11. Partially Implemented Features at Handoff

- **`product-service` Runtime Startup:** Hibernate 6 `CHAR(3)` validation fix (`@JdbcTypeCode(SqlTypes.CHAR)`) was provided; **clean startup on port `8081` is not yet confirmed**.
- **`inventory-service` Endpoints:** `StockService.deductBatch` and `POST /api/v1/stocks/deduct` exist, but Admin CRUD/read endpoints (`GET`/`POST`/`PUT /api/v1/stocks`) are not yet wired.
- **`cart-billing-service` Checkout Flow:** Schema, `Order`/`OrderItem` entities, and `BillingDtos` exist, but `CheckoutService.checkout(...)` currently throws `UnsupportedOperationException`.
- **`product-service` Single-Item Endpoint:** Only paginated `GET /api/v1/products` exists; `GET /api/v1/products/{id}` is needed for checkout price lookup.

---

## 12. Pending Features & Requirements at Handoff

1. **Complete `cart-billing-service`:** Implement `CartItem` entity, `CartItemRepository`, `OrderRepository`, `ProductClient` & `InventoryClient` (`RestClient`), full `CheckoutService` logic, and `CartBillingController`.
2. **Complete `inventory-service`:** Add `GET /api/v1/stocks`, `GET /api/v1/stocks/{productId}`, `PUT /api/v1/stocks` (upsert/restock), and `POST /api/v1/stocks/restock` (compensation).
3. **Global Exception Handling (`@RestControllerAdvice`):** Add consistent `400 Bad Request`, `404 Not Found`, and `409 Conflict` (duplicate SKU, insufficient stock, `ObjectOptimisticLockingFailureException`) JSON responses across all domain services.
4. **API Gateway CORS:** Configure global CORS in `api-gateway/src/main/resources/application.yml` so the Angular frontend can call port `8080`.
5. **Scaffold Real Angular Application (`supermarket-ui`):** Build the minimal monochrome Angular app with the planned feature-based folder structure, separate User/Admin dashboards, inline steppers, top-right slide-over cart drawer, and `Idempotency-Key` HTTP interceptor wired to `api-gateway` (`8080`).
6. **Testing:** Add unit tests and JUnit + Testcontainers (PostgreSQL) integration tests covering checkout concurrency (`@Version`).
7. **Future Scalability (Planned / Optional):** Redis caching for catalog & ephemeral carts, async event publishing for post-billing tasks, Admin vs. User authentication/RBAC.

---

## 13. Known Bugs & Unresolved Errors

1. **Unverified Fix — Hibernate 6 `CHAR(3)` Validation Error (`product-service`):**
   - *Error:* `Schema-validation: wrong column type encountered in column [currency] in table [products]; found [bpchar (Types#CHAR)], but expecting [varchar(3) (Types#VARCHAR)]`.
   - *Proposed Fix:* Add `@JdbcTypeCode(SqlTypes.CHAR)` alongside `@Column(nullable = false, length = 3, columnDefinition = "CHAR(3)")` in `Product.java`. **Must verify on startup** (alternative: change `V1__create_products.sql` to `VARCHAR(3)` and reset `product_db` if still empty).
2. **Unverified Flyway Filenames in Other Services:**
   - `product-service` previously failed because the migration file had a single underscore (`V1_create_products.sql`) instead of double underscores (`V1__create_products.sql`).
   - **Action Required:** Inspect `inventory-service` (`V1__create_stocks.sql`) and `cart-billing-service` (`V1__create_orders.sql`) to confirm both use **double underscores (`__`)** before starting them.
3. **Unverified Runtime Startup for Remaining Services:**
   - Only `product-service` startup has been attempted; `inventory-service`, `cart-billing-service`, and `api-gateway` have not yet been booted against PostgreSQL.

---

## 14. Architectural Decisions & Reasoning

- **Split `products` and `stocks` into separate microservices:** Catalog browsing is read-heavy while stock updates during checkout are write-heavy with high row-lock contention; decoupling them prevents checkout writes from degrading catalog read latency.
- **Database-per-Service (`product_db`, `inventory_db`, `billing_db`):** Enforces loose coupling, clear data ownership, and independent Flyway migration histories.
- **Flyway DDL + `ddl-auto: validate`:** Prevents Hibernate from silently mutating schemas while guaranteeing Java entities strictly match PostgreSQL tables at boot.
- **Optimistic Locking (`@Version`) + DB `CHECK (available_quantity >= 0)`:** Delivers high throughput without holding long pessimistic locks, backed by a hard database-level guardrail against negative inventory.
- **Root Maven Aggregator (`pom.xml`) + `<relativePath/>`:** Allows Cloud Shell Editor's Java Language Server (`jdt.ls`) to import all 4 modules as one workspace while each service still inherits from `spring-boot-starter-parent`.
- **Monochrome Minimal UI:** Explicitly requested by the user for a clean, professional aesthetic.

---

## 15. Coding Conventions & Constraints

- **Package Root Rule:** Each service's `@SpringBootApplication` main class **must** live in its root package (`com.supermarket.{product|inventory|billing|gateway}`), one level above `controller`, `service`, `repository`, `entity`, `dto`, and `client`.
- **Strict DTO Boundary:** Never return JPA `@Entity` objects from controllers; always use immutable Java `record` DTOs.
- **Exact Currency Math:** Always use `BigDecimal` (Java), `NUMERIC(10, 2)` (PostgreSQL), and integer paise math (TypeScript/JS). Format prices in `₹` (`en-IN`).
- **Lombok Usage:** Use `@Getter`, `@Setter`, `@Builder`, `@NoArgsConstructor`, `@AllArgsConstructor` on entities and `@RequiredArgsConstructor` for constructor injection.
- **Flyway Naming:** Strictly `V<version>__<description>.sql` (two underscores).
- **Developer Context & Preferences:** The user is learning Java and Spring Boot from scratch—keep explanations clear, practical, and provide direct code/commands rather than assuming deep framework familiarity.

---

## 16. Build, Configuration & Execution Instructions

### 1. Set Environment Variables

From Bash, enter a local PostgreSQL username and password. Export them in each shell that starts a database-backed service. Bash child processes inherit exported variables from their parent shell.

```bash
read -r -p "PostgreSQL username: " DB_USERNAME
read -r -s -p "PostgreSQL password: " DB_PASSWORD
printf '\n'
export DB_USERNAME DB_PASSWORD
```

When launching the gateway, also export its downstream URLs:

```bash
export PRODUCT_SERVICE_URL=http://127.0.0.1:8081
export INVENTORY_SERVICE_URL=http://127.0.0.1:8082
export BILLING_SERVICE_URL=http://127.0.0.1:8083
```

The database-backed services default to local PostgreSQL on port 5432. Set `PRODUCT_DB_URL`, `INVENTORY_DB_URL`, or `BILLING_DB_URL` to a full JDBC URL when a service uses another database host or port.

### 2. Start PostgreSQL & Verify Databases

From the repository root:

```bash
docker compose -f infra/docker-compose.yml up -d --wait postgres
docker compose -f infra/docker-compose.yml exec postgres psql -U "$DB_USERNAME" -d postgres -c '\l'
```

Confirm `product_db`, `inventory_db`, and `billing_db` exist. Compose publishes PostgreSQL on the host loopback address for local Spring Boot processes.

On an existing `pg_data` volume, use the PostgreSQL role and password already stored in the database. Changing the environment variables only changes the container configuration. To rotate a password, change it inside PostgreSQL first and update the environment used by Compose and the services. The database creation script runs on first initialization of an empty volume. If an existing volume is missing a database, create it using an authorized PostgreSQL role and keep the volume intact.

### 3. Compile All Microservices
```bash
cd ~/supermarket-microservices
mvn clean compile
```

### 4. Run Services (4 Separate Terminal Tabs)
```bash
# Tab 1 -- Product Service (Port 8081)
cd ~/supermarket-microservices/product-service && mvn spring-boot:run

# Tab 2 -- Inventory Service (Port 8082)
cd ~/supermarket-microservices/inventory-service && mvn spring-boot:run

# Tab 3 -- Cart & Billing Service (Port 8083)
cd ~/supermarket-microservices/cart-billing-service && mvn spring-boot:run

# Tab 4 -- API Gateway (Port 8080)
cd ~/supermarket-microservices/api-gateway && mvn spring-boot:run
```

### 5. Verify Service Startup

Confirm that the three database-backed services report successful Flyway migration or validation and complete Hibernate schema validation. Check the gateway and catalog with:

```bash
curl --fail --silent --show-error 'http://127.0.0.1:8080/api/v1/products?page=0&size=1'
```

This request should return a product page, which can be empty on a new database. The following sections cover stock, cart and checkout through the gateway.

### 6. Verify the P1 Catalog and Inventory APIs

Run these commands on a machine with Docker daemon access, bindable local ports and Maven repository access. Use a local development database for these checks. From the repository root:

```bash
read -r -p "PostgreSQL username: " DB_USERNAME
read -r -s -p "PostgreSQL password: " DB_PASSWORD
printf '\n'
export DB_USERNAME DB_PASSWORD
docker compose -f infra/docker-compose.yml up -d --wait postgres
docker compose -f infra/docker-compose.yml exec postgres psql -U "$DB_USERNAME" -d postgres -c '\l'
mvn clean compile
RUN_POSTGRES_TESTS=true mvn -pl product-service,inventory-service test
```

The tests boot the product and inventory Spring contexts, apply Flyway migrations, and use MockMvc against PostgreSQL. They insert test rows and remove those rows during cleanup. On an existing catalog, if Flyway reports duplicate normalized SKUs while applying V2, inspect the collisions before choosing which records to merge or rename:

```bash
docker compose -f infra/docker-compose.yml exec postgres psql -U "$DB_USERNAME" -d product_db -c 'SELECT upper(btrim(sku)) AS normalized_sku, array_agg(id ORDER BY id) AS ids FROM products GROUP BY 1 HAVING count(*) > 1;'
```

Start the four processes in separate terminals from the repository root. Set the exported database credentials above in each of the three database-backed terminals.

```bash
# Terminal 1
mvn -pl product-service spring-boot:run

# Terminal 2
mvn -pl inventory-service spring-boot:run

# Terminal 3
mvn -pl cart-billing-service spring-boot:run

# Terminal 4
export PRODUCT_SERVICE_URL=http://127.0.0.1:8081
export INVENTORY_SERVICE_URL=http://127.0.0.1:8082
export BILLING_SERVICE_URL=http://127.0.0.1:8083
mvn -pl api-gateway spring-boot:run
```

From a fifth terminal, confirm both paginated lists return HTTP 200 through the gateway, including on an empty database:

```bash
curl --fail-with-body -i 'http://127.0.0.1:8080/api/v1/products?page=0&size=10&search=headphone&category=Audio'
curl --fail-with-body -i 'http://127.0.0.1:8080/api/v1/stocks?page=0&size=10'
curl -i -X POST 'http://127.0.0.1:8082/api/v1/stocks/deduct' -H 'Content-Type: application/json' -d '[]'
```

The last request goes directly to inventory and should return HTTP 400 with a problem document. The same deduction path through the gateway returns HTTP 404. The cart service should start and validate its schema. Use the following checks for billing.

### 7. Verify the Cart API

From the repository root, with the development PostgreSQL container running and `DB_USERNAME` and `DB_PASSWORD` exported:

```bash
mvn -pl cart-billing-service test
RUN_POSTGRES_TESTS=true mvn -pl cart-billing-service test
```

The second command also exercises Flyway, JPA, and the cart HTTP contract against PostgreSQL, with mocked downstream services. After starting all four services as above, verify gateway routing to billing:

```bash
cart_url="http://127.0.0.1:8080/api/v1/carts/smoke-$(date +%s)"
curl --fail-with-body -i "$cart_url"
curl --fail-with-body -i -X DELETE "$cart_url/items"
```

Expect HTTP 200 with an empty `items` array, followed by HTTP 204. To exercise a write through the gateway with the live downstream services, set `product_id` to an existing product ID with at least one unit in stock, then run:

```bash
read -r -p "Product ID with available stock: " product_id
curl --fail-with-body -i -X POST "$cart_url/items" -H 'Content-Type: application/json' \
  --data "{\"productId\":$product_id,\"quantity\":1}"
curl --fail-with-body -i "$cart_url"
curl --fail-with-body -i -X DELETE "$cart_url/items"
```

Expect HTTP 200 with quantity 1 on POST, HTTP 200 with that line on GET, and HTTP 204 on clear.

### 8. Verify Durable Checkout

From the repository root, with local PostgreSQL running and `DB_USERNAME` and `DB_PASSWORD` exported:

```bash
mvn clean compile
RUN_POSTGRES_TESTS=true mvn -pl inventory-service,cart-billing-service test
```

The integration tests exercise the new migrations on startup, inventory replay and rejection, and billing recovery after an interrupted response. Start all four services as above for the live gateway check below. The commands create a disposable product and stock row and a real checkout receipt in the local database.

```bash
(
  set -euo pipefail
  gateway=http://127.0.0.1:8080/api/v1
  checkout_key=$(python3 -c 'import uuid; print(uuid.uuid4())')
  cart_url="$gateway/carts/smoke-$checkout_key"
  sku="SMOKE-$checkout_key"
  product_id=$(curl -fsS -X POST "$gateway/products" -H 'Content-Type: application/json' \
    --data "{\"sku\":\"$sku\",\"name\":\"Smoke Test Headphones\",\"category\":\"Audio\",\"unitPrice\":10.00}" |
    python3 -c 'import json,sys; print(json.load(sys.stdin)["id"])')
  curl -fsS -X POST "$gateway/stocks" -H 'Content-Type: application/json' \
    --data "{\"productId\":$product_id,\"sku\":\"$sku\",\"availableQuantity\":2}"
  curl -fsS -X POST "$cart_url/items" -H 'Content-Type: application/json' \
    --data "{\"productId\":$product_id,\"quantity\":1}"
  receipt=$(curl -fsS -X POST "$cart_url/checkout" -H "Idempotency-Key: $checkout_key")
  replay=$(curl -fsS -X POST "$cart_url/checkout" -H "Idempotency-Key: $checkout_key")
  test "$receipt" = "$replay"
  printf '%s\n' "$receipt"
  curl -fsS "$cart_url" | python3 -c 'import json,sys; assert json.load(sys.stdin)["items"] == []'
  curl -fsS "$gateway/stocks/$product_id" |
    python3 -c 'import json,sys; assert json.load(sys.stdin)["availableQuantity"] == 1'
  curl -fsS -X DELETE "$gateway/stocks/$product_id"
  curl -fsS -X DELETE "$gateway/products/$product_id"
)
```

This check leaves the completed receipt and operation history in the development databases.

### 9. Run and Verify the Angular UI

Use Node.js 22.12+ within the Node 22 release line, or another version compatible with Angular 21. [Angular compatibility table](https://angular.dev/reference/versions)

Start PostgreSQL and the four services using the earlier commands. From the repository root, run:

```bash
cd supermarket-ui
npm ci
npm test
npm run build
npm start
```

Open `http://localhost:4200/` for Shop or `http://localhost:4200/admin` for Admin. The frontend uses `http://127.0.0.1:8080/api/v1` by default. For a different gateway address, set `apiUrl` in `supermarket-ui/src/environments/environment.ts` before building. Set `UI_ORIGINS` on the gateway to a comma-separated list of permitted browser origins if serving the UI from a different origin. The default origins are exactly `http://localhost:4200` and `http://127.0.0.1:4200`. Use localhost or HTTPS and enable browser storage for the development customer ID and checkout retry key.

From a separate terminal, verify the browser preflight at the gateway:

```bash
curl -i -X OPTIONS 'http://127.0.0.1:8080/api/v1/carts/ui-smoke/checkout' \
  -H 'Origin: http://localhost:4200' \
  -H 'Access-Control-Request-Method: POST' \
  -H 'Access-Control-Request-Headers: content-type,idempotency-key'
```

Expect the response to allow the localhost origin, POST and both headers. Repeat with `Origin: https://unrelated.example` and confirm the response does not allow that origin.

For the browser smoke check:

1. In Admin, create an electronics product with a unique SKU and price of `10.25`. Create stock of 2. In Shop, search by SKU and select its category. Open Admin in another tab and edit the product, then confirm the Shop tab refreshes. A visible Shop tab refreshes on same-browser updates and polls every five seconds for changes from separate sessions.
2. Add the product. Confirm **Add to Cart** becomes the quantity stepper and **+** disables at 2. Drop to zero and confirm the original button returns. Add it again and open **Cart**. Confirm the cart slides in over the page. Verify Escape closes it, quantity edits recalculate the estimate exactly, and removal and clear work.
3. Add one unit and check out. Confirm the receipt shows ₹10.25, the cart clears, and stock becomes 1. In browser developer tools, record the checkout request's `Idempotency-Key`; a retry of an interrupted checkout in the same browser should send the same header, including after page reload. The durable checkout commands above also verify exact receipt replay without changing the cart key in browser storage.
4. In Admin, update the quantity, then delete stock and delete the product. Confirm Shop refreshes and the product disappears. The Admin view provides development operations. Backend role enforcement remains a separate milestone.

### 10. Verify CI and Configure Service Boundaries

The [verification workflow](.github/workflows/verify.yml) runs on pull requests, on pushes to the default branch names, and by manual dispatch. It runs Maven verification with PostgreSQL, Angular tests and a production build, and the [Chromium smoke test](supermarket-ui/tests/checkout.browser.mjs). The browser test uses a fresh development database and deliberately loses the response to a committed checkout to test recovery after reload. [Playwright CI setup](https://playwright.dev/docs/ci)

To run just the browser test against an already running development stack, start the UI on loopback with `npm start -- --host 127.0.0.1`. In a second terminal from the repo root, run:

```bash
cd supermarket-ui
npm ci
npm install --no-save --package-lock=false playwright@1.56.1
npx --no-install playwright install --only-shell chromium
node tests/checkout.browser.mjs
```

For single-host development, product, inventory and billing listen on `127.0.0.1`. The gateway routes inventory collection GET/POST/PUT and numeric product-ID GET/DELETE. Both stock deduction endpoints are direct inventory calls. For a private multi-host deployment, configure `SERVICE_BIND_ADDRESS` per service and restrict ingress on the private network. Only the intended service callers should reach direct endpoints.

Each database-backed service accepts its own login through `PRODUCT_DB_USERNAME` and `PRODUCT_DB_PASSWORD`, `INVENTORY_DB_USERNAME` and `INVENTORY_DB_PASSWORD`, or `BILLING_DB_USERNAME` and `BILLING_DB_PASSWORD`. The original `DB_USERNAME` and `DB_PASSWORD` remain the local development fallback. Provision and grant the service roles in PostgreSQL before using these overrides. Authorization for the admin and customer APIs remains pending before shared access.

### 11. Cloud Shell Editor IDE Tip
If Java classpath/package red squiggles reappear, ensure the workspace root is `supermarket-microservices/`, then run Command Palette (`Ctrl+Shift+P`) -> **`Java: Clean Java Language Server Workspace`** -> **Reload and delete**.

---

## 17. Previous Approaches That Failed or Were Rejected

- **Opening Home Directory / Missing Root `pom.xml`:** Caused Cloud Shell's Java extension to report `(no project)` and false `main.java.com...` package errors. Resolved with a root aggregator `pom.xml` using the Maven `xmlns` namespace.
- **Omitting `<relativePath/>` in Child `<parent>` Blocks:** Caused Maven to search `../pom.xml` for `spring-boot-starter-parent` and fail. Resolved by adding `<relativePath/>` to all 4 child `pom.xml` files.
- **Single-Underscore Flyway Filenames (`V1_create_*.sql`):** Silently skipped by Flyway, causing `Schema-validation: missing table [products]`. Resolved by renaming to double underscores (`V1__create_*.sql`).
- **Adding Only `columnDefinition = "CHAR(3)"` on `Product.currency`:** Still failed Hibernate 6 JDBC type validation (`Types#VARCHAR` vs `Types#CHAR`). Superseded by `@JdbcTypeCode(SqlTypes.CHAR)`.
- **`import com.supermarket.product.dto.*;` in `ProductController.java`:** Failed compilation because records are nested inside `ProductDtos`; fixed to `import com.supermarket.product.dto.ProductDtos.*;`.
- **Rejected Product/UI Designs:** Grocery items & USD pricing (replaced with Electronics & INR `₹`), always-visible pinned cart sidebar (replaced with top-right Cart button + slide-over overlay), colored themes (replaced with monochrome UI), Hibernate `ddl-auto: update` (rejected in favor of Flyway).

---

## 18. Recommended Next Steps at Handoff

See [PROGRESS.md](PROGRESS.md) for the current development roadmap.

1. **Verify All 4 Services Boot Cleanly:** Confirm `product-service` (`8081`) starts with `@JdbcTypeCode(SqlTypes.CHAR)`, verify `V1__` double-underscore filenames in `inventory-service` and `cart-billing-service`, and boot all 4 services against PostgreSQL.
2. **Finish `product-service` & `inventory-service` Endpoints:** Add `GET /api/v1/products/{id}` and Admin stock CRUD/read endpoints (`GET`/`PUT /api/v1/stocks`, `POST /api/v1/stocks/restock`).
3. **Implement `cart-billing-service` End-to-End:** Create `CartItem` entity, repositories, `RestClient` classes (`ProductClient`, `InventoryClient`), complete `CheckoutService` (idempotency + price fetch + stock deduction + receipt snapshot), and `CartBillingController`.
4. **Add `@RestControllerAdvice` & Gateway CORS:** Standardize `400`/`404`/`409` JSON error payloads across all services and enable global CORS in `api-gateway` for Angular.
5. **Scaffold & Wire the Angular Frontend (`supermarket-ui`):** Build the minimal monochrome Angular app (User Dashboard with inline steppers, Admin Dashboard CRUD, top-right Cart slide-over overlay, `Idempotency-Key` interceptor) connected to `api-gateway` (`8080`).
6. **Add Integration Tests & Production Hardening:** Write JUnit + Testcontainers (PostgreSQL) tests for checkout concurrency (`@Version`) and externalize all DB credentials via environment variables.