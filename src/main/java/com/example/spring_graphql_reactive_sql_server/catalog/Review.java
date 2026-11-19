package com.example.spring_graphql_reactive_sql_server.catalog;

/**
 * One row of {@code dbo.review}. {@code createdAt} is UTC with no offset, formatted
 * {@code yyyy-MM-dd'T'HH:mm:ss}. {@code bookId} selects the subscription stream.
 * The GraphQL {@code book} field is loaded separately.
 */
public record Review(
		Integer id,
		Integer bookId,
		String reviewer,
		int rating,
		String comment,
		String createdAt) {
}
