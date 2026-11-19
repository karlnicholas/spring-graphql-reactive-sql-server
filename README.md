# Spring GraphQL on WebFlux and SQL Server

A small reactive GraphQL API for a library catalog. HTTP and WebSocket run on Spring WebFlux. SQL runs through the [mssqllib](https://mssqllib.org/) R2DBC driver, `org.mssqllib.r2dbc.mssql:r2dbc-mssql:1.0.1`. Flyway creates the tables when the application starts.

This is a local demo. It has no authentication. Do not expose it beyond a machine you trust.

mssqllib is not affiliated with Microsoft, and it is not the R2DBC project that publishes `io.r2dbc:r2dbc-mssql`. Do not put both drivers on the classpath. Both register `io.r2dbc.spi.ConnectionFactoryProvider`.

## Why these tables

GraphQL pays off when the client chooses a shape across related records. One flat table can only back a list. This demo uses three:

| Table | Role |
| --- | --- |
| `dbo.author` | A person who wrote books |
| `dbo.book` | A book, with a foreign key to its author |
| `dbo.review` | A short note on a book |

One query can ask for a book, the author's name, and the reviews. The server loads the nested authors in one `SELECT` and the nested reviews in one `SELECT`, instead of querying once per book.

Text columns are sized `NVARCHAR(n)`, not `NVARCHAR(MAX)`. This driver leaves `materializeLobs` off by default, and then it does not map `varchar(max)`, `nvarchar(max)`, `varbinary(max)`, or `xml` to `String`.

Identity columns are `INT`. SQL Server labels a `BIGINT` result with type token `0x7F`. r2dbc-mssql 1.0.1 does not decode that token, so a `BIGINT` id cannot be read back. `INT` uses token `0x38`, which this version does decode.

## Queries, mutations, and subscriptions

GraphQL is not read-only. The spec has three root operations:

- **Query** reads. A missing id is `null`.
- **Mutation** writes. Create, update, and delete belong here. Fields inside one mutation run one after another, not in parallel. A missing id is an error, and the field is null. An update replaces the input fields. It does not patch a single column.
- **Subscription** is a stream. `reviewAdded` pushes reviews created after the client connects. The stream is in memory in this process. A restart clears it, and a second instance does not see the first instance's events.

Deleting an author who still has books fails with a GraphQL error. Delete the books first. Deleting a book also deletes its reviews, because the foreign key cascades.

## Run it

You need Java 21 and SQL Server listening on `localhost:1433`. Create the database and a login that can create and write tables. This is the local setup the application properties expect:

```sql
CREATE DATABASE demographqlreactive;
CREATE LOGIN demographqlreactiveuser WITH PASSWORD = 'demographqlreactivepassword';
USE demographqlreactive;
CREATE USER demographqlreactiveuser FOR LOGIN demographqlreactiveuser;
ALTER ROLE db_owner ADD MEMBER demographqlreactiveuser;
```

The password is a local demo value, stored in `src/main/resources/application.properties`. Change it before you point the app at any other server.

`trustServerCertificate=true` skips TLS certificate checks. That matches a local SQL Server whose certificate is not in the JVM trust store. Remove it when the JVM already trusts the server.

Start the app:

```bash
./mvnw spring-boot:run
```

On Windows:

```bat
mvnw.cmd spring-boot:run
```

Flyway applies `src/main/resources/db/migration` through JDBC. GraphQL does not use that JDBC connection. The Microsoft JDBC driver is on the classpath only so Flyway can run. Queries, mutations, and the subscription use R2DBC.

| | |
| --- | --- |
| GraphiQL | http://localhost:8080/graphiql |
| HTTP endpoint | `POST http://localhost:8080/graphql` |
| WebSocket subscriptions | `ws://localhost:8080/graphql` |
| Printed schema | http://localhost:8080/graphql/schema |

`requests.http` has a few calls for the IntelliJ HTTP Client. Open subscriptions in GraphiQL. The page uses the WebSocket endpoint.

The seed rows are Ursula K. Le Guin (id `1`, two books) and Octavia E. Butler (id `2`, one book).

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

`titleContains` is a case-insensitive substring. `%`, `_`, and `[` in the text are matched as characters, not as wildcards.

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

## How a write returns its new id

`Statement.returnGeneratedValues` throws `UnsupportedOperationException` in this driver. Spring Data R2DBC `save()` on a new entity calls that method, so this project does not use `ReactiveCrudRepository` for inserts. `LibraryRepository` inserts with `OUTPUT INSERTED...` and reads the new row from the result. Spring turns `:name` markers into the driver's `@` markers because the connection metadata name is `Microsoft SQL Server`.

## Tests

`./mvnw test` needs the same local database. The tests create rows whose names start with `GraphqlTest` and delete those rows afterward. They do not delete the seed catalog.

## Layout

```
src/main/java/.../catalog     rows, SQL, and write rules
src/main/java/.../graphql     query, mutation, subscription, and batch loaders
src/main/resources/graphql    schema
src/main/resources/db/migration   Flyway
```

`LibraryController` maps nested `author`, `books`, `reviews`, and `book` with `@BatchMapping`.
