# Shopping Cart — Java 25 / Spring Boot / JPA

A REST API demonstrating CRUD, JPA master-detail relationships and a Maker–Checker approval flow.


how to run

Go to Run "ShopApplication"
Edit Environment variables
include this if you need to authenticate
SHOP_MAKER_PASSWORD=maker; SHOP_CHECKER_PASSWORD=checker
if use want to bypass authenticate
set this in program args
--spring.profiles.active=local-noauth

## Stack

- JDK 25, Maven, Spring Boot 4.0.6
- Spring MVC, Spring Data JPA, Hibernate, Bean Validation, Lombok
- Spring Security (HTTP Basic and service-level role authorization)
- H2 persistent database for local use; in-memory database for tests

## Packages

```text
com.saravanjs.shop
├── ShopApplication.java
├── config       # Security and REST exception handling
├── controller   # REST endpoints
├── dto          # Request/response records
├── entity       # JPA entities, approval flag and order lifecycle
├── repo         # Spring Data JPA repositories
└── service      # Transactional business operations
```

## Entity relationships

```text
orders (MASTER)  1 ─── N  items (DETAIL)  N ─── 1  products
                                                     │ 1
                                                     │
                                                     │ 0..1
                                                 inventory
```

| Table | Columns (simplified) |
| --- | --- |
| products | id, sku, name, price, approval_flag, updated_by, updated_at |
| inventory | id, product_id, quantity, approval_flag, updated_by, updated_at |
| orders | id, customer_name, status, created_at, approval_flag, updated_by, updated_at |
| items | id, order_id, product_id, quantity, unit_price, updated_by, updated_at |

Products, inventory and orders map the flag using `@Enumerated(EnumType.STRING)`
to the `approval_flag` column. Supported values: `DRAFT` and `APPROVED`.
The flag is initialized server-side, never accepted from a request DTO, and
is returned as `approvalFlag` for those three entities. Items have no separate
approval flag: their editability and eligibility for processing are determined
by the master order's approval flag and status.

Each of the four table rows also has `updated_by` and `updated_at` columns
exposed as `updatedBy` and `updatedAt` in API responses. The common mapped
superclass uses Spring Data JPA `@LastModifiedBy` and `@LastModifiedDate`,
with an AuditorAware backed by the authenticated user. The date is stored
as an Instant and returned as an ISO-8601 UTC timestamp.
The initial insert records the maker; a subsequent actual row update records
who performed it (e.g. the checker on approval). This is the latest modifier,
not an immutable creator or a historical audit trail. No client-supplied
updatedBy or updatedAt is accepted. Reading a row does not change either audit value. Approval changes the master order row without updating detail rows; their updatedBy and updatedAt keep the last user and time of an actual detail edit.

## Maker–Checker

| Operation | Maker (kannan) | Checker (rakesh) |
| --- | --- | --- |
| Read records | Yes | Yes |
| Create drafts | Yes | No |
| Edit/delete drafts | Yes | No |
| Approve product, inventory or order | No | Yes |
| Checkout and change order lifecycle status | No | Yes |
| Edit/delete approved records | No | No |

1. Maker creates a product draft; checker approves it.
2. Maker creates inventory for an approved product; checker approves inventory.
3. Maker creates a draft order with items referring to approved products.
4. Checker approves the master order. The approval covers all details without copying the flag to item rows.
5. Checker checks out the approved order. Stock must be approved and sufficient.

## Order lifecycle

Order status is independent of the Maker–Checker approval flag.

| Current status | Allowed next statuses |
| --- | --- |
| DRAFT | APPROVED (dedicated approve endpoint), CANCELLED |
| APPROVED | PENDING, ON_HOLD, PROCESSING, CANCELLED, FAILED |
| PENDING | ON_HOLD, PROCESSING, CANCELLED, FAILED |
| ON_HOLD | PENDING, CANCELLED, FAILED |
| PROCESSING | COMPLETED, CANCELLED, FAILED |
| COMPLETED | REFUNDED |
| CANCELLED, FAILED, REFUNDED | Terminal; no next status |

A checker may approve a draft order (covering its items), or cancel the draft
without approving it. A cancelled draft keeps its DRAFT approval flag and cannot
be edited. All subsequent lifecycle changes require APPROVED and the CHECKER role.
Approval flags remain unchanged by status transitions.

POST /api/orders/{id}/checkout or PATCH status PROCESSING starts processing and
deducts approved inventory in one transaction. A hold must be released to PENDING
before processing. Cancelling or failing a PROCESSING order releases stock exactly
once; other cancellation/failure transitions do not alter inventory. Failed checkout
rolls back all changes and retains the previous order status.
COMPLETED represents fulfillment, while REFUNDED records an externally confirmed
refund (no payment gateway or physical return/restock is simulated).

Approved rows cannot be amended or deleted in this demo; a production amendment/
restocking workflow should use new change requests and an audit/history model.

Spring Security uses authenticated HTTP Basic credentials and method-level
`@PreAuthorize` rules. Users have distinct roles. This is a local lab, not a
production authentication or maker/checker audit system. It does not yet support
submission/rejection details, revision history, identity/time approval audit or Keycloak.

## JPA behavior

- `ShopOrder` owns its `OrderItem` details via
  `@OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)`.
- `OrderItem` owns order/product foreign keys. Inventory has a unique product FK.
- Saving a master cascades its details. Deleting a draft master deletes details, not products.
- Removing a detail deletes the orphan row; item prices are copied from the catalog.
- Pessimistic locks serialize draft edits/approval and inventory deduction.
- Order totals use BigDecimal. Insufficient stock rolls back the entire checkout.
- Lombok uses targeted getters/setters and protected no-arg constructors for JPA;
  controllers and services use `@RequiredArgsConstructor`.

## Run locally (Windows PowerShell)

```powershell
$env:JAVA_HOME = 'C:\java\jdk25'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
mvn clean test
$env:SHOP_MAKER_PASSWORD = Read-Host -MaskInput 'Set a local maker password'
$env:SHOP_CHECKER_PASSWORD = Read-Host -MaskInput 'Set a local checker password'
mvn spring-boot:run
```

Offline cache on this machine:

```powershell
mvn -o '-Dmaven.repo.local=C:\mavenrepo20' clean package
# Set both SHOP_*_PASSWORD environment variables as above before running.
java -jar target/shop-0.0.1-SNAPSHOT.jar
```

API: http://localhost:8080. The demo binds to loopback by default.
The app requires the two passwords through environment variables; there are no default passwords. Use distinct strong passwords and never use Basic auth over unencrypted external traffic.

### Temporary local testing without login

For local development only, activate `local-noauth` (instead of the normal
profile) when you do not need to test Maker-Checker authorization:

```powershell
mvn spring-boot:run '-Dspring-boot.run.profiles=local-noauth'
# Or in IntelliJ, set Active profiles to local-noauth.
```

This profile does not require password variables, disables login and method-level
role enforcement, and records `updatedBy=System` for new or changed rows.
Business rules (draft/approval, state transitions and stock checks) still apply.
It refuses a web-server bind address other than 127.0.0.1 and rejects non-loopback
and cross-origin requests. Never expose this profile through a proxy or deploy
it to shared environments. Use `local-noauth,demo` to populate an empty local
database in this mode. To restore normal authentication, remove `local-noauth`
and configure both passwords again. The existing Postman security assertions
are intended for the normal secured profile, not this temporary mode.

For temporary mode, import only `postman/ShoppingCart.System.postman_collection.json`.
It has 47 requests and requires no Postman environment. The collection variables
contain `baseUrl=http://127.0.0.1:8080`, `userId=System`, and automatically
captured IDs. Run all four folders in order to test product, inventory, order,
order detail CRUD, and all nine order statuses. Approval endpoints are called
as System because approval remains a business-state requirement. Disposable
drafts are deleted; approved records remain, so use a test database. Existing
audit values are not modified retroactively.

H2 data is kept in `data/shop.mv.db`. For an existing pre-approval database,
back up your data and migrate products, inventory and orders to add and backfill approval_flag
and update the order status constraint before starting. If upgrading from the previous version, migrate existing CHECKED_OUT rows to COMPLETED after confirming they were fulfilled, and expand the allowed status values. Existing rows also require adding and backfilling updated_by and updated_at from known audit information (or a documented unknown user and migration timestamp if history is unavailable) before making the column NOT NULL. The new app is tested on
a clean schema. Production should use controlled migrations and a managed database.

If upgrading from a version where items had its own approval flag, back up the
database, stop the app, and explicitly remove the redundant column before
restarting (Hibernate update does not drop old columns):

```sql
ALTER TABLE items DROP COLUMN IF EXISTS approval_flag;
```

Do not drop the approval_flag column from products, inventory or orders.

## Sample data (demo profile)

The optional demo profile populates a completely empty database through
the existing Maker-Checker service methods and JPA auditing. It skips
initialization if **any** of the four tables already contains data.
The seed is transactional and is not repeated on subsequent starts.

| Entity | Sample rows |
| --- | ---: |
| Products | 7 (6 approved, 1 draft) |
| Inventory | 6 (5 approved, 1 draft) |
| Orders | 9 (one in each order status) |
| Items | 18 (two per order) |

The data includes realistic product prices and quantities, draft and approved
records, all nine order statuses, stock deductions/releases and populated
updatedBy/updatedAt fields. Refunded is a simulated lifecycle status only.

After setting both SHOP_*_PASSWORD environment variables as above, run:

```powershell
mvn spring-boot:run '-Dspring-boot.run.profiles=demo'
# Or run the packaged application:
java -jar target/shop-0.0.1-SNAPSHOT.jar --spring.profiles.active=demo
# One-shot population (seeds the database, then closes the app gracefully):
java -jar target/shop-0.0.1-SNAPSHOT.jar --spring.profiles.active=demo --shop.seed.exit=true --spring.main.web-application-type=none
```

Use a new empty database for the demo if your existing database contains
real data. The default profile never inserts sample records automatically.
The initializer uses trusted local startup fixture authorization only and
does not expose a seeding or impersonation REST endpoint.

## REST endpoints

### Swagger UI / OpenAPI

Start the application using the local passwords configured above, then open:

- [Swagger UI](http://localhost:8080/swagger-ui/index.html) (also `/swagger-ui.html`)
- [OpenAPI JSON](http://localhost:8080/v3/api-docs)

Springdoc OpenAPI 3.0.2 generates the schemas directly from the Spring MVC
controllers and DTOs. Click **Authorize**, enter `kannan` (Maker) or `rakesh`
(Checker) and the corresponding local password, then use **Try it out**.
Switch credentials when moving from draft operations to approval or checkout.
The documentation is public on the local server; all `/api/**` requests still
require authentication and service-level role checks. Authorization is not
persisted by Swagger UI. Disable documentation in deployments where it should
not be exposed (`springdoc.api-docs.enabled=false` and
`springdoc.swagger-ui.enabled=false`).

### Postman collection

1. Import `postman/ShoppingCart.postman_collection.json` and
   `postman/ShoppingCart.local.postman_environment.json` in Postman.
2. Select **Shopping Cart - Local** and enter `makerPassword` and
   `checkerPassword` as local values (the same passwords passed to the app).
   Do not share or export the populated secrets.
3. Open the collection and select **Run collection**. Run all six folders
   in their defined order, with one iteration. `baseUrl` defaults to
   `http://localhost:8080`.

The 59 requests exercise every CRUD endpoint, role restrictions, input validation,
all nine order statuses, inventory deduction/release, order totals and auditing.
The collection captures record IDs automatically and generates a fresh product
SKU each run. Individual requests that use IDs depend on earlier requests.
Use a dedicated test database: disposable drafts are deleted, but approved
products, inventory and terminal orders remain for inspection. No real payment
or refund is performed.

The integration suite checks the Swagger UI and OpenAPI contract and replays
the collection's requests, HTTP status expectations and generated-ID captures
against the in-memory database using MockMvc. Postman runs the additional
JavaScript response assertions when you run the collection.

Both roles can GET lists and individual records. Only Maker may POST creates,
PUT updates or DELETE drafts. Only Checker may POST approval and checkout and PATCH lifecycle status.

| Resource | Base path | Approval |
| --- | --- | --- |
| Products | /api/products | POST /api/products/{id}/approve |
| Inventory | /api/inventory | POST /api/inventory/{id}/approve |
| Orders | /api/orders | POST /api/orders/{id}/approve |
| Order items | /api/orders/{id}/items | Approved with order |

Additional operations (Checker only):

- POST /api/orders/{id}/checkout — starts PROCESSING and deducts stock.
- PATCH /api/orders/{id}/status — body e.g. {"status":"COMPLETED"}.
  Approval must use the dedicated /approve endpoint. Invalid transitions return 409.
Use `shopping-cart.http` with an HTTP client to run the sequence end to end. Set the private client variables makerPassword and checkerPassword locally; do not commit them.

Example PowerShell:

```powershell
$api = 'http://localhost:8080/api'
$maker = @{ Authorization = 'Basic ' + [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes(("kannan:" + $env:SHOP_MAKER_PASSWORD))) }
$checker = @{ Authorization = 'Basic ' + [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes(("rakesh:" + $env:SHOP_CHECKER_PASSWORD))) }
$p = Invoke-RestMethod "$api/products" -Headers $maker -Method Post -ContentType 'application/json' -Body '{"sku":"KB-001","name":"Keyboard","price":89.90}'
Invoke-RestMethod "$api/products/$($p.id)/approve" -Headers $checker -Method Post
$stock = Invoke-RestMethod "$api/inventory" -Headers $maker -Method Post -ContentType 'application/json' -Body (@{productId=$p.id;quantity=20} | ConvertTo-Json)
Invoke-RestMethod "$api/inventory/$($stock.id)/approve" -Headers $checker -Method Post
$order = Invoke-RestMethod "$api/orders" -Headers $maker -Method Post -ContentType 'application/json' -Body (@{customerName='Saravanan';items=@(@{productId=$p.id;quantity=2})} | ConvertTo-Json -Depth 4)
Invoke-RestMethod "$api/orders/$($order.id)/approve" -Headers $checker -Method Post
Invoke-RestMethod "$api/orders/$($order.id)/checkout" -Headers $checker -Method Post
Invoke-RestMethod "$api/orders/$($order.id)/status" -Headers $checker -Method Patch -ContentType 'application/json' -Body '{"status":"COMPLETED"}'
Invoke-RestMethod "$api/inventory/$($stock.id)" -Headers $checker
```

Expected stock after checkout: 18. Expected total: 179.80.
Use a new SKU when repeating.

## HTTP status codes

- 201 Created; 200 OK; 204 No Content
- 400 Bad Request — validation
- 401 Unauthorized — missing/invalid credentials
- 403 Forbidden — wrong role
- 404 Not Found — missing entity or detail
- 409 Conflict — invalid flag/state, unapproved product/stock, duplicate, or insufficient stock

## Tests

Integration tests verify JPA cascade/orphans, draft CRUD, master-detail approval,
real HTTP Basic credentials, unauthorized/forbidden requests, checkout protection,
transactional stock rollback, all lifecycle states, one-time stock release, and authenticated per-row last-modifier auditing.

