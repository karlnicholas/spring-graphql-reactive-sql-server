package com.example.spring_graphql_reactive_sql_server;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.graphql.test.autoconfigure.tester.AutoConfigureGraphQlTester;
import org.springframework.boot.graphql.test.autoconfigure.tester.AutoConfigureHttpGraphQlTester;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.context.annotation.Import;
import org.springframework.graphql.test.tester.GraphQlTester;
import org.springframework.graphql.test.tester.HttpGraphQlTester;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Flux;
import reactor.test.StepVerifier;

/**
 * End-to-end WebFlux + GraphQL + R2DBC integration test backed by the SQL Server 2025
 * Testcontainer from {@link TestcontainersConfiguration}. Flyway creates and seeds the tables.
 *
 * <p>Named {@code *IT} so default {@code mvn package} / {@code mvn test} stays free of Docker.
 * Run with {@code mvn verify -Pit} or directly from IntelliJ.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureGraphQlTester
@AutoConfigureHttpGraphQlTester
@AutoConfigureWebTestClient
class LibraryGraphqlIT {

	@Autowired
	@Qualifier("graphQlTester")
	private GraphQlTester graphQl;

	@Autowired
	private HttpGraphQlTester http;

	@Autowired
	private WebTestClient webClient;

	@Autowired
	private DatabaseClient databaseClient;

	@AfterEach
	void removeRowsCreatedByTests() {
		databaseClient.sql("DELETE FROM dbo.review WHERE reviewer LIKE 'GraphqlTest%'")
				.fetch()
				.rowsUpdated()
				.then(databaseClient.sql("""
						DELETE FROM dbo.book
						WHERE title LIKE 'GraphqlTest%'
						   OR author_id IN (SELECT id FROM dbo.author WHERE last_name LIKE 'GraphqlTest%')
						""")
						.fetch()
						.rowsUpdated())
				.then(databaseClient.sql("DELETE FROM dbo.author WHERE last_name LIKE 'GraphqlTest%'")
						.fetch()
						.rowsUpdated())
				.block();
	}

	@Test
	void httpQueryReturnsSeedAuthor() {
		http.document("{ author(id: \"1\") { lastName } }")
				.execute()
				.errors()
				.verify()
				.path("author.lastName")
				.entity(String.class)
				.isEqualTo("Le Guin");
	}

	@Test
	void seedBookIncludesAuthorAndReview() {
		graphQl.document("""
				query {
				  book(id: "1") {
				    title
				    publishedYear
				    author { firstName lastName }
				    reviews { reviewer rating createdAt }
				  }
				}
				""")
				.execute()
				.errors()
				.verify()
				.path("book.title").entity(String.class).isEqualTo("A Wizard of Earthsea")
				.path("book.publishedYear").entity(Integer.class).isEqualTo(1968)
				.path("book.author.lastName").entity(String.class).isEqualTo("Le Guin")
				.path("book.reviews[0].reviewer").entity(String.class).isEqualTo("Avery Chen")
				.path("book.reviews[0].createdAt").entity(String.class).isEqualTo("2026-01-15T15:00:00");
	}

	@Test
	void nestedAuthorBooksUseTheBatchMapper() {
		graphQl.document("""
				query {
				  author(id: "1") { books { title } }
				}
				""")
				.execute()
				.errors()
				.verify()
				.path("author.books")
				.entityList(Object.class)
				.hasSize(2);
	}

	@Test
	void titleFilterIsCaseInsensitive() {
		graphQl.document("""
				query {
				  books(titleContains: "eArThSeA") { title }
				}
				""")
				.execute()
				.errors()
				.verify()
				.path("books")
				.entityList(Object.class)
				.hasSize(1)
				.path("books[0].title")
				.entity(String.class)
				.isEqualTo("A Wizard of Earthsea");
	}

	@Test
	void createUpdateAndDeleteRoundTrip() {
		String lastName = uniqueLast();
		String authorId = createAuthor("Ada", lastName);
		String bookId = createBook(authorId, "GraphqlTest Original", "9780000000001");

		graphQl.document("""
				query ($id: ID!) {
				  book(id: $id) { title author { lastName } }
				}
				""")
				.variable("id", bookId)
				.execute()
				.errors()
				.verify()
				.path("book.title").entity(String.class).isEqualTo("GraphqlTest Original")
				.path("book.author.lastName").entity(String.class).isEqualTo(lastName);

		Map<String, Object> replacement = new HashMap<>();
		replacement.put("title", "GraphqlTest Retitled");
		replacement.put("isbn", null);
		replacement.put("publishedYear", 2001);
		replacement.put("authorId", authorId);
		graphQl.document("""
				mutation ($id: ID!, $input: BookInput!) {
				  updateBook(id: $id, input: $input) { title isbn publishedYear }
				}
				""")
				.variable("id", bookId)
				.variable("input", replacement)
				.execute()
				.errors()
				.verify()
				.path("updateBook.title").entity(String.class).isEqualTo("GraphqlTest Retitled")
				.path("updateBook.isbn").valueIsNull()
				.path("updateBook.publishedYear").entity(Integer.class).isEqualTo(2001);

		String reviewId = createReview(bookId, "GraphqlTest Sam");
		graphQl.document("""
				query ($id: ID!) {
				  book(id: $id) { reviews { id reviewer } }
				}
				""")
				.variable("id", bookId)
				.execute()
				.errors()
				.verify()
				.path("book.reviews[0].id").entity(String.class).isEqualTo(reviewId);

		delete("deleteReview", reviewId);
		delete("deleteBook", bookId);
		delete("deleteAuthor", authorId);

		graphQl.document("query ($id: ID!) { author(id: $id) { id } }")
				.variable("id", authorId)
				.execute()
				.errors()
				.verify()
				.path("author")
				.valueIsNull();
	}

	@Test
	void deleteAuthorWithBooksFails() {
		String authorId = createAuthor("Grace", uniqueLast());
		createBook(authorId, "GraphqlTest Kept", null);
		graphQl.document("mutation ($id: ID!) { deleteAuthor(id: $id) }")
				.variable("id", authorId)
				.execute()
				.errors()
				.expect(error -> error.getMessage() != null && error.getMessage().contains("still has books"))
				.verify()
				.path("deleteAuthor")
				.valueIsNull();
	}

	@Test
	void missingMutationIdIsAnError() {
		graphQl.document("mutation { deleteBook(id: \"999999999\") }")
				.execute()
				.errors()
				.expect(error -> error.getMessage() != null && error.getMessage().contains("was not found"))
				.verify()
				.path("deleteBook")
				.valueIsNull();
	}

	@Test
	void missingQueryIdIsNull() {
		graphQl.document("{ book(id: \"999999999\") { title } }")
				.execute()
				.errors()
				.verify()
				.path("book")
				.valueIsNull();
	}

	@Test
	void duplicateIsbnIsRejected() {
		String authorId = createAuthor("Lin", uniqueLast());
		createBook(authorId, "GraphqlTest First Isbn", "9780000000002");
		graphQl.document("""
				mutation ($input: BookInput!) {
				  createBook(input: $input) { id }
				}
				""")
				.variable("input", bookInput(authorId, "GraphqlTest Second Isbn", "9780000000002"))
				.execute()
				.errors()
				.expect(error -> error.getMessage() != null && error.getMessage().contains("rejected"))
				.verify()
				.path("createBook")
				.valueIsNull();
	}

	@Test
	void invalidRatingIsRejected() {
		String authorId = createAuthor("Edsger", uniqueLast());
		String bookId = createBook(authorId, "GraphqlTest Rated", null);
		Map<String, Object> input = new HashMap<>();
		input.put("bookId", bookId);
		input.put("reviewer", "GraphqlTest Sam");
		input.put("rating", 9);
		input.put("comment", "Out of range.");
		graphQl.document("""
				mutation ($input: ReviewInput!) {
				  createReview(input: $input) { id }
				}
				""")
				.variable("input", input)
				.execute()
				.errors()
				.expect(error -> error.getMessage() != null && error.getMessage().contains("rating must be"))
				.verify()
				.path("createReview")
				.valueIsNull();
	}

	@Test
	void subscriptionReceivesANewReview() throws Exception {
		String authorId = createAuthor("Sub", uniqueLast());
		String bookId = createBook(authorId, "GraphqlTest Streamed", null);
		Flux<String> reviewers = graphQl.document("""
				subscription ($bookId: ID!) {
				  reviewAdded(bookId: $bookId) { reviewer }
				}
				""")
				.variable("bookId", bookId)
				.executeSubscription()
				.toFlux("reviewAdded.reviewer", String.class);

		StepVerifier verifier = StepVerifier.create(reviewers)
				.expectNext("GraphqlTest Sam")
				.thenCancel()
				.verifyLater();
		Thread.sleep(500);
		createReview(bookId, "GraphqlTest Sam");
		verifier.verify(Duration.ofSeconds(5));
	}

	@Test
	void exposesActuatorHealthAndDiagnostics() {
		webClient.get()
				.uri("/actuator/health")
				.exchange()
				.expectStatus().isOk()
				.expectBody()
				.jsonPath("$.status").isEqualTo("UP");

		webClient.get()
				.uri("/diagnostics/db")
				.exchange()
				.expectStatus().isOk()
				.expectBody()
				.jsonPath("$.authMode").isEqualTo("SqlPassword")
				.jsonPath("$.principal").isNotEmpty()
				.jsonPath("$.databaseName").isNotEmpty()
				.jsonPath("$.spid").isNumber();

		webClient.get()
				.uri("/diagnostics/pool")
				.exchange()
				.expectStatus().isOk()
				.expectBody()
				.jsonPath("$.pooled").isEqualTo(true)
				.jsonPath("$.maxAllocatedSize").isEqualTo(4);

		webClient.get()
				.uri("/diagnostics/performance")
				.exchange()
				.expectStatus().isOk()
				.expectBody()
				.jsonPath("$.enabled").isEqualTo(true)
				.jsonPath("$.activities.STATEMENT_EXECUTE.count").isNumber();

		webClient.get()
				.uri("/actuator/metrics/r2dbc.mssql.statement.execute")
				.exchange()
				.expectStatus().isOk();
	}

	private String createAuthor(String firstName, String lastName) {
		return graphQl.document("""
				mutation ($input: AuthorInput!) {
				  createAuthor(input: $input) { id }
				}
				""")
				.variable("input", Map.of("firstName", firstName, "lastName", lastName))
				.execute()
				.errors()
				.verify()
				.path("createAuthor.id")
				.entity(String.class)
				.get();
	}

	private String createBook(String authorId, String title, String isbn) {
		return graphQl.document("""
				mutation ($input: BookInput!) {
				  createBook(input: $input) { id title }
				}
				""")
				.variable("input", bookInput(authorId, title, isbn))
				.execute()
				.errors()
				.verify()
				.path("createBook.id")
				.entity(String.class)
				.get();
	}

	private String createReview(String bookId, String reviewer) {
		Map<String, Object> input = new HashMap<>();
		input.put("bookId", bookId);
		input.put("reviewer", reviewer);
		input.put("rating", 5);
		input.put("comment", "A streamed review.");
		return graphQl.document("""
				mutation ($input: ReviewInput!) {
				  createReview(input: $input) { id }
				}
				""")
				.variable("input", input)
				.execute()
				.errors()
				.verify()
				.path("createReview.id")
				.entity(String.class)
				.get();
	}

	private static Map<String, Object> bookInput(String authorId, String title, String isbn) {
		Map<String, Object> input = new HashMap<>();
		input.put("title", title);
		input.put("isbn", isbn);
		input.put("publishedYear", 1999);
		input.put("authorId", authorId);
		return input;
	}

	private void delete(String field, String id) {
		graphQl.document("mutation ($id: ID!) { " + field + "(id: $id) }")
				.variable("id", id)
				.execute()
				.errors()
				.verify()
				.path(field)
				.entity(Boolean.class)
				.isEqualTo(true);
	}

	private static String uniqueLast() {
		return "GraphqlTest" + Long.toUnsignedString(System.nanoTime());
	}

}
