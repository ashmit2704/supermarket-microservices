# SuperMarket development progress

**Audit date** 8 December 2026

The backend is implemented and verified in Google Cloud Shell. The Angular workspace and a built bundle are present. The integrated browser flow and the latest gateway hardening still need a live run.

## Cloud Shell verification

The project owner reported successful PostgreSQL initialization, Flyway migrations, Maven integration tests, startup of all four services, and the checkout smoke test through the API Gateway. The smoke test verified the receipt, cart clearance, and a single stock deduction across repeated requests with the same idempotency key. This closes the original P0 and P1 backend runtime checks. Later changes are tracked separately below.

## P3 reproducible verification and service boundaries

- Added a GitHub Actions workflow that initializes a disposable PostgreSQL container, executes the PostgreSQL-backed Maven tests, installs Angular dependencies from the existing lockfile, runs frontend unit tests and builds the UI. The Chromium smoke test creates stock in Admin, checks the shopper quantity limit, interrupts the first checkout response after the gateway commits it, reloads the page, then verifies the original key, the same receipt, an empty cart and one stock deduction. [Verification workflow](.github/workflows/verify.yml), [browser smoke test](supermarket-ui/tests/checkout.browser.mjs)
- The gateway now forwards only public stock collection and numeric product-ID routes. Both deduction endpoints remain outside gateway routing. Database-backed HTTP services bind to loopback by default. Each service can use its own database credentials while retaining the shared local credentials as a fallback. [Gateway routes](api-gateway/src/main/resources/application.yml), [runtime configuration](PROJECT_CONTEXT.md#10-verify-ci-and-configure-service-boundaries)
- Maven compilation and test compilation passed. A Spring-based harness verified the configured path and method allowlist, loopback defaults, and shared and service-specific database credentials. Workflow shell snippets and the existing Angular lockfile were checked. Hosted CI, live route and CORS checks with the new configuration, and the browser smoke test remain pending.
- Shared deployment still requires an identity provider and a role and customer ownership contract, transport and access controls for the private services, and database grants for the separate login roles. The configuration changes provide the credential and bind settings for that deployment.

## P0 implementation update

- **Configuration completed.** Compose and the three datasource configurations now use `DB_USERNAME` and `DB_PASSWORD`. Each database-backed service keeps a localhost JDBC default and accepts a service-specific URL override. Compose binds PostgreSQL to host loopback and checks readiness over TCP using the configured PostgreSQL user. [Startup and existing-volume instructions](PROJECT_CONTEXT.md#16-build-configuration--execution-instructions)
- **Configuration verified.** A fresh four-module Maven compile passed. Spring Boot's YAML loader resolved the credentials and tested both default and overridden JDBC URLs for each service. Compose validation confirmed the loopback bind, health-check interpolation, and errors for missing credentials.
- **Runtime baseline verified in Cloud Shell.** PostgreSQL, Flyway and startup of all four services were confirmed by the project owner.

## P1 catalog and inventory implementation update

- **Completed.** Product lookup by ID, bounded and stable pagination, case-insensitive name or SKU search and category filtering, validated price precision, normalized SKU conflict handling on create and update, and a Flyway V2 unique index. Stock now supports paginated reads, lookup, creation, upsert and deletion. Deduction batches validate individual lines and update stock timestamps. Both services return standard problem documents for invalid requests, missing records and write conflicts.
- **Contract decisions.** Product ID is the shared identity and product remains authoritative for SKU and price. Existing product hard delete and SKU editing are preserved. Stock deletion and stock SKU synchronization are explicit admin operations. Stock PUT accepts the last-read version to reject stale absolute edits. The Angular update below documents catalog refresh behavior.
- **Validation completed.** All modules passed Maven compile and test-compile. A socket-free Spring MVC check verified HTTP 400 for empty batches, null entries, negative quantity and missing product ID.
- **Integration tests passed in Cloud Shell.** The PostgreSQL suite covers catalog search and paging, SKU conflicts, price validation, stock lifecycle, stale edits, rollback and concurrent deductions.
- **Follow-up.** Cart persistence and APIs are covered by the cart implementation update. The durable checkout update records the forward recovery decision.

## P1 cart persistence and API implementation update

- **Completed.** Billing persists per-customer cart lines and exposes read, add, quantity update, remove and clear through the existing gateway route. Billing Flyway V2 adds optimistic locking to existing cart rows. The original uniqueness constraint remains in place for concurrent first adds. Invalid requests, missing records and write conflicts return problem documents.
- **Contract decisions.** POST increments quantity and PUT sets it. Both check active products and current stock using HTTP clients with bounded timeouts. Quantity checks reflect availability at the time of the call. Stock is deducted by checkout. Reads and removals work independently of the catalog and inventory services. Customer IDs remain local-development identifiers until authorization is added.
- **Validation completed.** Maven compile and test-compile passed for the reactor. The three cart service unit tests passed in a local harness using cached test dependencies.
- **Runtime verified in Cloud Shell.** Maven integration tests and the gateway checkout smoke test passed, including cart clearance.

## P1 durable checkout implementation update

- **Completed.** Checkout requires a canonical UUID `Idempotency-Key`. Billing binds it to the customer and persists the cart's authoritative INR prices, SKUs, names and quantities before calling inventory. The inventory operation records its outcome atomically with stock changes. A completed retry returns the same receipt. Receipt finalization and cart clearing run together in billing.
- **Recovery decision.** The process recovers by moving the same checkout forward on retry. It does not issue compensating stock changes after an ambiguous reply. Cart mutations and attempts with another key receive 409 while one checkout is pending. A definitive stock rejection keeps the cart and releases it for edits. After an ambiguous failure, the client must retain the original UUID and submit it again. There is no background recovery worker.
- **Validation completed.** Maven compiled application and test sources for the full reactor. Eight cart and checkout unit tests passed through a local harness, including retries after lost inventory replies or failed billing finalization.
- **Runtime verified in Cloud Shell.** PostgreSQL integration tests, Flyway migrations, gateway checkout, receipt replay, cart clearance and one stock deduction were confirmed.
- **Deployment boundary.** The new inventory operation has an internal path outside gateway routing. Direct service access still requires deployment-level protection before shared use.

## P2 Angular storefront and admin implementation update

- **Completed in source.** Angular CLI workspace with standalone routes, Signals, an HttpClient checkout interceptor, paginated name/SKU and category filters, stock-aware inline quantity steppers, a monochrome cart drawer, receipts, and product and stock CRUD. The cart uses integer paise. Browser storage retains an ambiguous checkout key across navigation and reloads.
- **Catalog visibility.** Shop loads current data on entry or focus, listens for same-browser admin changes, and polls every five seconds while visible for changes from other sessions. Admin stock edits submit the last-read version. Stock is deleted separately before a product is removed through the admin UI.
- **Gateway configuration checked.** CORS defaults to the two localhost Angular origins and allows the checkout header and OPTIONS. Maven compilation passed, and the Spring Cloud Gateway properties bound correctly in a local harness. Live preflight and browser-to-gateway behavior are pending. The admin route is a view for local development. It does not enforce roles.
- **Angular verification.** The lockfile and a built bundle are present. The new CI workflow uses the lockfile. This sandbox currently has no Node.js or npm on PATH, and the integrated browser run remains pending. [Manual UI checks](PROJECT_CONTEXT.md#9-run-and-verify-the-angular-ui)

## Verification and migration history

- **Fresh compile passed.** `mvn -o compile` on a temporary copy without existing `target/` artifacts compiled all four modules with OpenJDK 21. This independently confirms the handoff’s reported Cloud Shell compile.
- **SQL and Compose configuration checked.** `docker compose -f infra/docker-compose.yml config --quiet` passed. A temporary PostgreSQL 16.16 cluster accepted the database initialization and all three V1 scripts in single-user mode. All migration names use the required double underscore. This verifies SQL execution and filenames. Flyway discovery and Hibernate schema validation were subsequently verified by the Cloud Shell startup.
- **Historical sandbox limitation.** The original audit could not access Docker or bind PostgreSQL sockets. The project owner later verified runtime startup and checkout in Cloud Shell.
- **Historical test limitation.** The initial audit had no test sources and an incomplete offline Surefire cache. The PostgreSQL tests added in P1 subsequently passed in Cloud Shell.
- **History comes from the handoff.** Git metadata was unavailable in the supplied workspace. The current aggregator, child `<relativePath/>` declarations, explicit nested DTO imports, and corrected migration names address the earlier workspace, Maven parent, Java import, and Flyway filename issues in [PROJECT_CONTEXT.md](PROJECT_CONTEXT.md#17-previous-approaches-that-failed-or-were-rejected). The documented HTML/CSS/JS prototype is a historical milestone. The standalone prototype was absent from the original checkout. The Angular workspace was subsequently implemented.

## Requirements against current implementation

| Requirement | Status and evidence |
| --- | --- |
| FR-1 User and Admin dashboards | Implemented in Angular source. Shop and Admin are separate views with same-browser updates and cross-session polling. Browser verification is pending. |
| FR-2 Electronics catalog and INR | Partial. Product records carry SKU, name, category and price, with INR defaulted in Java and PostgreSQL and omitted from the write DTO. Categories are free text and the database accepts other currency codes. Angular displays INR and supports electronics categories. The snapshot contains no seed catalog. [Product entity](product-service/src/main/java/com/supermarket/product/entity/Product.java), [product DDL](product-service/src/main/resources/db/migration/V1__create_products.sql) |
| FR-3 Browsing and filtering | Implemented in code. Product listing includes name/SKU search, category filtering, stable and capped paging, plus single-product lookup for pricing. PostgreSQL verification passed in Cloud Shell. [Product controller](product-service/src/main/java/com/supermarket/product/controller/ProductController.java), [product repository](product-service/src/main/java/com/supermarket/product/repository/ProductRepository.java) |
| FR-4 Stock-bounded inline stepper | Implemented in source. The catalog stepper uses current available stock and removes the line at zero. Browser verification is pending. |
| FR-5 Cart slide-over | Implemented in Angular source with a top-right trigger, right-side modal drawer and translucent backdrop. Browser verification is pending. |
| FR-6 Cart and atomic billing | Implemented in code. Cart APIs check live availability, and checkout calculates exact totals, deducts stock through a retry-safe operation, stores the receipt and clears purchased cart contents. PostgreSQL verification passed. Browser verification is pending. [Billing migration](cart-billing-service/src/main/resources/db/migration/V1__create_orders.sql), [checkout service](cart-billing-service/src/main/java/com/supermarket/billing/service/CheckoutService.java) |
| FR-7 Admin CRUD | Product and stock operations are available in the admin UI. Backend verification passed. Browser verification and authorization for shared access remain pending. [Product controller](product-service/src/main/java/com/supermarket/product/controller/ProductController.java), [stock controller](inventory-service/src/main/java/com/supermarket/inventory/controller/StockController.java), [stock DTOs](inventory-service/src/main/java/com/supermarket/inventory/dto/StockDtos.java) |
| NFR-1 Strict monochrome | Implemented in the Angular styles. Visual browser verification is pending. |
| NFR-2 Project structure and database governance | Backend structure is in place. Four Maven modules use root-package boot classes, DTO boundaries, and environment-driven gateway route URIs. Three logical databases share one PostgreSQL instance. The services configure Flyway and Hibernate `ddl-auto: validate`, with Spring Data JPA for data access. The feature-based Angular workspace and a built bundle are present. A fresh CI build remains pending. [Maven aggregator](pom.xml), [gateway routes](api-gateway/src/main/resources/application.yml), [database initialization](infra/init-databases.sql) |
| NFR-3 Concurrency and integrity | Inventory-side design is implemented. A transaction wraps the whole batch, expected shortages throw an unchecked exception, `@Version` detects competing writes and a PostgreSQL check prevents negative stock. PostgreSQL integration tests cover rollback and contention. Billing now recovers across the two service databases by retrying the durable inventory operation. Backend integration tests passed in Cloud Shell. [Stock service](inventory-service/src/main/java/com/supermarket/inventory/service/StockService.java), [stock entity](inventory-service/src/main/java/com/supermarket/inventory/entity/Stock.java), [stock DDL](inventory-service/src/main/resources/db/migration/V1__create_stocks.sql) |
| NFR-4 Financial precision | `BigDecimal` and `NUMERIC(10,2)` are present in product and billing models. Product price input now enforces precision and scale. Checkout uses authoritative `BigDecimal` prices and rejects totals beyond the database precision. The frontend uses integer paise and Indian currency formatting. Frontend test execution is pending. |
| NFR-5 Idempotent billing | Implemented in code. UUID validation, ownership checks, saved receipt replay and inventory operation deduplication are in place. Checkout replay and one stock deduction were verified in Cloud Shell. |
| NFR-6 Planned scalability | Product and stock pagination and explicit HikariCP pool sizes in product and inventory are present. Redis and async post-billing events remain pending. |

## Audit findings and remaining architectural gaps

- **Development database access is shared.** P0 replaced the literal credential settings and restricted the published port to loopback. The three databases provide separate namespaces and migration histories. Service-specific database grants are still pending. Compose initializes the databases only when its data volume is first initialized. [Product config](product-service/src/main/resources/application.yml), [inventory config](inventory-service/src/main/resources/application.yml), [billing config](cart-billing-service/src/main/resources/application.yml), [Compose](infra/docker-compose.yml)
- **Catalog validation is implemented.** Both write paths normalize SKU before comparison, updates exclude the current product, and V2 backs concurrent requests with database uniqueness. Price requests enforce the database precision and scale. Flyway and the integration tests passed in Cloud Shell.
- **Stock validation and error responses are implemented.** Malformed batches return 400. Missing records, stock shortages, unique constraints and optimistic conflicts use 404 or 409 as applicable. Repeated batch lines consume their combined quantity. The PostgreSQL integration suite passed in Cloud Shell.
- **Product and stock lifecycle uses separate operations.** Existing hard delete and SKU editing remain available. The admin UI requires deleting stock before deleting its product and shows when stock SKU needs synchronization. Direct API calls across databases can still leave orphan records.
- **Inventory and billing have independent transaction boundaries.** Billing records the priced attempt before inventory is called. Inventory commits the outcome alongside stock updates. Retrying that operation lets billing recover after an ambiguous response and finalize the same order.
- **Receipts are reconstructed from snapshots.** Checkout stores product names and immutable sale data with stable line ordering. Billing V3 backfills names on legacy order lines from the saved SKUs. Only completed orders are returned as receipts.
- **Gateway boundary tightened.** The gateway exposes stock CRUD only. Both stock deduction endpoints are available on inventory service HTTP only. CORS is configured. Shared deployments still need customer authentication, admin roles and protection for direct service traffic. [Gateway routes](api-gateway/src/main/resources/application.yml)

## Prioritised development roadmap

1. **P0 — Complete.** PostgreSQL initialization, Flyway migrations and all four service startups verified in Cloud Shell.
2. **P1 — Complete.** Catalog, inventory and cart APIs implemented, with PostgreSQL-backed Maven verification confirmed in Cloud Shell.
3. **P1 — Complete.** Durable checkout verified through the gateway with receipt replay, cart clearance and a single stock deduction.
4. **P2 — UI implemented.** Run the Angular tests, build and integrated browser smoke test in CI. The workspace already contains a lockfile and build output.
5. **P3 — In progress.** CI workflow, gateway stock allowlist and local service bind defaults are in place. Run the new checks. Choose the shared identity provider and role claims, enforce admin and cart ownership, and provision per-service PostgreSQL privileges for the deployment. Revisit optional Redis and async billing events after the shared flow is stable.

The handoff’s architecture remains the basis for this roadmap. Each service owns its database, schema changes use Flyway, and cross-service access uses HTTP. P0 changed configuration and documentation. P1 added catalog, inventory, cart and checkout functionality through new versioned migrations. The original V1 migrations remain intact.
