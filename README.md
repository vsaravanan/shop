# Shopping Cart - Java 25 / Spring Boot / JPA

A REST API demonstrating CRUD and the JPA master-detail pattern.

## Stack

- JDK 25, Maven, Spring Boot 4.0.6
- Spring MVC, Spring Data JPA, Hibernate, Bean Validation
- Lombok (Spring Boot-managed version, compile-time annotation processing)
- H2 database (persistent local file for development; in-memory for tests)

## Package structure

```text
com.saravanjs.shop
��� ShopApplication.java
��� config       # Global REST exception handler
��� controller   # REST endpoints
��� dto          # Request/response records
��� entity       # JPA entities and order status
��� repo         # Spring Data JPA repositories
��� service      # Transactional business logic
```

## Lombok

Entities use `@Getter`, targeted `@Setter`, and protected `@NoArgsConstructor`.
Controllers and the service use `@RequiredArgsConstructor` for constructor injection.
Custom domain constructors and master-detail collection methods remain explicit.
Avoid `@Data` on JPA entities to keep equality and string traversal of lazy relationships under control.

## Entity relationships

```
orders (MASTER)          items (DETAIL)           products
+----------------+       +----------------+       +----------------+
| id PK          | 1   N | id PK          | N   1 | id PK          |
| customer_name  |-------| order_id FK    |-------| sku UNIQUE     |
| status         |       | product_id FK  |       | name           |
| created_at     |       | quantity       |       | price          |
+----------------+       | unit_price     |       +----------------+
                         +----------------+               | 1
                                                          | 0..1
                                                  +----------------+
                                                  | inventory      |
                                                  | id PK          |
                                                  | product_id FK  |
                                                  | quantity       |
                                                  +----------------+
```

- **ShopOrder** is the aggregate root/master. Its collection of OrderItem objects
  is mapped with `@OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)`.
- **OrderItem** is the detail, owning the order and product foreign keys with `@ManyToOne`.
- **Inventory** references one product using `@OneToOne` and a unique foreign key.
- Both the master and its details are saved together in a single transaction.
- Removing a detail from the master's collection deletes its database row.
- Deleting a draft order also deletes its detail rows, not the referenced products.
- Item unit prices are copied from the product on insertion. Order totals and line
  subtotals are calculated with BigDecimal, not stored separately.
- Draft carts do not reserve inventory. Checkout locks inventory in product-ID order
  and deducts stock atomically. Insufficient stock rolls back the entire checkout.
- Completed orders are read-only. No authentication, payment, shipping, or tax is implemented.

## Run on Windows PowerShell

```powershell
$env:JAVA_HOME = 'C:\java\jdk25'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
java -version
mvn clean test
mvn spring-boot:run
```

If Maven cannot access the network on this machine, its existing local cache can be used:

```powershell
mvn -o '-Dmaven.repo.local=C:\mavenrepo20' test
mvn -o '-Dmaven.repo.local=C:\mavenrepo20' spring-boot:run
```

The API listens on http://localhost:8080. H2 saves data to `data/shop.mv.db`.
This is a development database and schema setup; for production, use database migrations
and a managed database. Collection endpoints are unpaginated for simplicity.

## CRUD endpoints

| Resource | Create | Read | Update | Delete |
|---|---|---|---|---|
| Products | POST /api/products | GET /api/products[/{id}] | PUT /api/products/{id} | DELETE /api/products/{id} |
| Inventory | POST /api/inventory | GET /api/inventory[/{id}] | PUT /api/inventory/{id} | DELETE /api/inventory/{id} |
| Orders | POST /api/orders | GET /api/orders[/{id}] | PUT /api/orders/{id} | DELETE /api/orders/{id} |
| Items | POST /api/orders/{id}/items | GET /api/orders/{id}/items[/{itemId}] | PUT /api/orders/{id}/items/{itemId} | DELETE /api/orders/{id}/items/{itemId} |

Additional operation: POST /api/orders/{id}/checkout.

Orders support nested items on creation. Update the order header and individual items
via their dedicated PUT routes. A product can occur once per order. Updates to inventory
and detail rows change quantities, not their parent relationships.

## Example workflow

Use IntelliJ IDEA HTTP Client or VS Code REST Client with `shopping-cart.http`,
or run the following commands in PowerShell after starting the app:

```powershell
$api = 'http://localhost:8080/api'
$p = Invoke-RestMethod "$api/products" -Method Post -ContentType 'application/json' -Body '{"sku":"KB-001","name":"Keyboard","price":89.90}'
$stock = Invoke-RestMethod "$api/inventory" -Method Post -ContentType 'application/json' -Body (@{productId=$p.id;quantity=20} | ConvertTo-Json)
$order = Invoke-RestMethod "$api/orders" -Method Post -ContentType 'application/json' -Body (@{customerName='Saravanan';items=@(@{productId=$p.id;quantity=2})} | ConvertTo-Json -Depth 4)
$order | ConvertTo-Json -Depth 5
$itemId = $order.items[0].id
Invoke-RestMethod "$api/orders/$($order.id)/items/$itemId" -Method Put -ContentType 'application/json' -Body '{"quantity":3}'
Invoke-RestMethod "$api/orders/$($order.id)/checkout" -Method Post
Invoke-RestMethod "$api/inventory/$($stock.id)"
```

Expected stock after checkout: 17. Expected order total: 269.70.
Use a new unique SKU when repeating the example.

## HTTP status codes

- 201 Created - new entity/detail
- 200 OK - successful reads, updates and checkout
- 204 No Content - successful deletion
- 400 Bad Request - invalid or missing fields
- 404 Not Found - nonexistent entity or item not belonging to the requested order
- 409 Conflict - duplicate SKU/inventory/item, insufficient stock, checked-out
  order mutation, or a database foreign-key restriction

## Tests

`mvn test` runs Spring Boot integration tests against an isolated H2 database.
Tests cover CRUD, cascaded inserts and deletes, price snapshots, checkout, rollback, and REST request validation.

