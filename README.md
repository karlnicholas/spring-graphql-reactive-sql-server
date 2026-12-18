# spring-graphql-reactive-sql-server

A Spring Boot demonstration of a reactive GraphQL API on Microsoft SQL Server, and a working example of the [mssqllib](http://www.mssqllib.org) R2DBC driver.

[mssqllib](http://www.mssqllib.org) is a public-domain R2DBC driver for SQL Server. It speaks TDS over JDK NIO sockets and Reactor. Installation, the current release, authentication, and the Spring Boot guide are on that site.

This is a local demo of a library catalog. It has no authentication. Keep it on a machine you trust.

## What the demo does

HTTP and WebSocket run on WebFlux. `spring-boot-starter-graphql` serves the schema. `spring-boot-starter-data-r2dbc` supplies the connection factory, the pool, and `DatabaseClient`. `LibraryRepository` uses that client for SQL.

GraphQL pays off when the client chooses a shape across related records. This demo uses three tables:

| Table | Role |
| --- | --- |
| `dbo.author` | A person who wrote books |
| `dbo.book` | A book, with a foreign key to its author |
| `dbo.review` | A short note on a book |

One query can ask for a book, the author's name, and the reviews. The server loads the nested authors in one `SELECT` and the nested reviews in one `SELECT`.

`src/main/resources/db/migration/V1__create_library.sql` creates those tables when the application starts. The seed rows are Ursula K. Le Guin (id `1`, two books) and Octavia E. Butler (id `2`, one book). The API listens on port 8080.

Text columns are `NVARCHAR(n)`. With the driver's default `materializeLobs=false`, `row.get` reads those bounded strings as `String`.

## Queries, mutations, and subscriptions

The schema has three root operations:

- **Query** reads. A missing id is `null`.
- **Mutation** writes. Create, update, and delete belong here. Fields inside one mutation run one after another. A missing id is an error, and the field is null. An update replaces the input fields.
- **Subscription** is a stream. `reviewAdded` pushes reviews created after the client connects. The stream is in memory in this process. A restart clears it, and a second instance does not see the first instance's events.

Deleting an author who still has books fails with a GraphQL error. Delete the books first. Deleting a book also deletes its reviews, because the foreign key cascades.

## Prerequisites

- Java 17
- Docker Desktop (recommended — zero setup via `mvnw spring-boot:test-run` and `mvnw verify -Pit`, which automatically start `mcr.microsoft.com/mssql/server:2025-latest` via Testcontainers), **or** a standalone SQL Server listening on `localhost:1433` for `mvnw spring-boot:run`

## Run with Docker (zero setup — recommended)

With Docker Desktop running, start the application backed by an automatic SQL Server 2025 Testcontainer:

```text
mvnw spring-boot:test-run
```

On Windows:

```text
mvnw.cmd spring-boot:test-run
```

Or run `TestSpringGraphqlReactiveSqlServerApplication` directly from IntelliJ. Stopping the process automatically stops and removes the Docker container.

## Build & integration tests

`mvnw package` (and `mvnw test`) compiles and packages the application **without** starting Docker or requiring a running SQL Server.

To run the Testcontainers integration suite (`LibraryGraphqlIT`) with Docker Desktop running:

```text
mvnw verify -Pit
```

On Windows:

```text
mvnw.cmd verify -Pit
```

## Run against a standalone SQL Server

If you prefer an existing SQL Server on `localhost:1433`, create the database and a login that can create and write tables. This is the local setup `application.properties` expects:

```sql
CREATE DATABASE demographqlreactive;
CREATE LOGIN demographqlreactiveuser WITH PASSWORD = 'demographqlreactivepassword';
USE demographqlreactive;
CREATE USER demographqlreactiveuser FOR LOGIN demographqlreactiveuser;
ALTER ROLE db_owner ADD MEMBER demographqlreactiveuser;
```

The password is a local demo value, stored in `src/main/resources/application.properties`. Change it before you point the app at any other server.

## Run

```text
mvnw spring-boot:run
```

On Windows:

```text
mvnw.cmd spring-boot:run
```

| | |
| --- | --- |
| GraphiQL | http://localhost:8080/graphiql |
| HTTP endpoint | `POST http://localhost:8080/graphql` |
| WebSocket subscriptions | `ws://localhost:8080/graphql` |
| Printed schema | http://localhost:8080/graphql/schema |
| DB diagnostics | http://localhost:8080/diagnostics/db |
| Pool diagnostics | http://localhost:8080/diagnostics/pool |
| Performance diagnostics | http://localhost:8080/diagnostics/performance |
| Actuator health | http://localhost:8080/actuator/health |
| Driver statement timer | http://localhost:8080/actuator/metrics/r2dbc.mssql.statement.execute |

`requests.http` has a few calls for the IntelliJ HTTP Client. Open subscriptions in GraphiQL. The page uses the WebSocket endpoint.

### Read a book and its author

```graphql
query {
  book(id: "1") {
    title
    publishedYear
    author { firstName lastName }
    reviews { reviewer rating comment createdAt }
  }
}
```

### Filter books

`titleContains` is a case-insensitive substring. `%`, `_`, and `[` in the text are matched as characters.

```graphql
query {
  books(titleContains: "earthsea") {
    id
    title
    author { lastName }
  }
}
```

### Create, replace, and delete

```graphql
mutation {
  createAuthor(input: { firstName: "Ada", lastName: "Lovelace" }) {
    id
    firstName
    lastName
  }
}
```

```graphql
mutation {
  createBook(input: {
    title: "Notes on the Analytical Engine"
    isbn: "9780000000099"
    publishedYear: 1843
    authorId: "<id from createAuthor>"
  }) {
    id
    title
    author { lastName }
  }
}
```

An ISBN that is already stored is rejected. Omit `isbn`, or set it to null on update, to store no ISBN. On a fresh database the first created author is id `3`, after the two seed authors.

```graphql
mutation {
  createReview(input: {
    bookId: "4"
    reviewer: "Ada"
    rating: 5
    comment: "First note in the catalog."
  }) {
    id
    createdAt
  }
}
```

`createdAt` is UTC with no offset, from a `DATETIME2(0)` column, such as `2026-01-15T15:00:00`. `rating` is 1 through 5.

```graphql
mutation {
  deleteBook(id: "4")
}
```

### Subscribe, then add a review

```graphql
subscription {
  reviewAdded(bookId: "1") {
    reviewer
    rating
    comment
  }
}
```

Leave that running and send `createReview` from a second panel. `bookId` is optional. Without it, the stream includes every new review.

## The driver in this project

The connection URL uses the mssqllib scheme `r2dbc:mssql://`. Host, port, and database are required. The driver id is `mssql`:

```text
spring.r2dbc.url=r2dbc:mssql://demographqlreactiveuser:demographqlreactivepassword@localhost:1433/demographqlreactive?trustServerCertificate=true
```

`trustServerCertificate=true` skips the local certificate check.

Keep `io.r2dbc:r2dbc-mssql` off this classpath. Both jars register an `io.r2dbc.spi.ConnectionFactoryProvider`, and which one answers is then undefined.

`Statement.returnGeneratedValues` throws on this driver. Spring Data repository `save` of a new entity calls that method, so inserts in `LibraryRepository` use `DatabaseClient` SQL with `OUTPUT INSERTED` and read the new row from the result. The connection metadata name is `Microsoft SQL Server`, so Spring Data's `SqlServerDialect` rewrites `:name` markers to the driver's `@` markers.

`reactor-core` is excluded from the driver dependency so Spring Boot's Reactor version is the one on the classpath. The pom uses `spring-boot-starter-data-r2dbc`, `spring-boot-starter-graphql`, and `spring-boot-starter-webflux`, so Boot starts the reactive server, serves GraphQL on that stack, and applies `spring.r2dbc.pool.*`.

## Performance observability

`R2dbcPerformanceConfiguration` registers `R2dbcPerformanceMonitor` on `TdsLibOptions.PERFORMANCE_LOG_CALLBACK` (`r2dbc-mssql` `1.1.0`). Driver activities (`CONNECTION`, `PRELOGIN`, `TLS_HANDSHAKE`, `LOGIN`, `STATEMENT_QUEUED`, `STATEMENT_REQUEST_BUILD`, `STATEMENT_FIRST_SERVER_RESPONSE`, `STATEMENT_EXECUTE`) are recorded in Micrometer (`/actuator/metrics/r2dbc.mssql.*`, `/actuator/prometheus`) and summarized at `/diagnostics/performance` with zero observability dependencies inside the driver.

To graph `r2dbc_mssql_*` metrics locally in Prometheus (`http://localhost:9090`) while the app is running:

```powershell
docker run --rm -p 9090:9090 -v "${PWD}\prometheus.yml:/etc/prometheus/prometheus.yml" prom/prometheus
```

More Spring Boot wiring, including Microsoft Entra login and GraphQL on WebFlux, is in the [mssqllib Spring Boot guide](http://www.mssqllib.org/spring.html).

## Layout

```text
src/main/java/.../catalog          rows, SQL, and write rules
src/main/java/.../graphql          query, mutation, subscription, and batch loaders
src/main/resources/graphql         schema
src/main/resources/db/migration    V1__create_library.sql
```

`LibraryController` maps nested `author`, `books`, `reviews`, and `book` with `@BatchMapping`.
