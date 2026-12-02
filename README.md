# spring-graphql-reactive-sql-server

A Spring Boot demonstration of a reactive GraphQL API on Microsoft SQL Server, and a working example of the [mssqllib](http://www.mssqllib.org) R2DBC driver.

[mssqllib](http://www.mssqllib.org) is a public-domain R2DBC driver for SQL Server. It speaks TDS over JDK NIO sockets and Reactor. This project depends on [`org.mssqllib.r2dbc.mssql:r2dbc-mssql:1.0.5`](http://www.mssqllib.org). Installation, the current release, authentication, and the Spring Boot guide are on that site.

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

- Java 21
- SQL Server listening on `localhost:1433`

Create the database and a login that can create and write tables. This is the local setup `application.properties` expects:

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
| Actuator health | http://localhost:8080/actuator/health |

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

## Tests

`mvnw test` needs the same local database. The tests create rows whose names start with `GraphqlTest` and delete those rows afterward. They leave the seed catalog in place.

## The driver in this project

The connection URL uses the mssqllib scheme `r2dbc:mssql://`. Host, port, and database are required. The driver id is `mssql`:

```text
spring.r2dbc.url=r2dbc:mssql://demographqlreactiveuser:demographqlreactivepassword@localhost:1433/demographqlreactive?trustServerCertificate=true
```

`trustServerCertificate=true` skips the local certificate check.

Keep `io.r2dbc:r2dbc-mssql` off this classpath. Both jars register an `io.r2dbc.spi.ConnectionFactoryProvider`, and which one answers is then undefined.

`Statement.returnGeneratedValues` throws on this driver. Spring Data repository `save` of a new entity calls that method, so inserts in `LibraryRepository` use `DatabaseClient` SQL with `OUTPUT INSERTED` and read the new row from the result. The connection metadata name is `Microsoft SQL Server`, so Spring Data's `SqlServerDialect` rewrites `:name` markers to the driver's `@` markers.

`reactor-core` is excluded from the driver dependency so Spring Boot's Reactor version is the one on the classpath. The pom uses `spring-boot-starter-data-r2dbc`, `spring-boot-starter-graphql`, and `spring-boot-starter-webflux`, so Boot starts the reactive server, serves GraphQL on that stack, and applies `spring.r2dbc.pool.*`.

More Spring Boot wiring, including Microsoft Entra login and GraphQL on WebFlux, is in the [mssqllib Spring Boot guide](http://www.mssqllib.org/spring.html).

## Layout

```text
src/main/java/.../catalog          rows, SQL, and write rules
src/main/java/.../graphql          query, mutation, subscription, and batch loaders
src/main/resources/graphql         schema
src/main/resources/db/migration    V1__create_library.sql
```

`LibraryController` maps nested `author`, `books`, `reviews`, and `book` with `@BatchMapping`.
