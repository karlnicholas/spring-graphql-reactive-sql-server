package com.example.spring_graphql_reactive_sql_server.catalog;

/** Fields for {@code createReview}. */
public record ReviewInput(Integer bookId, String reviewer, Integer rating, String comment) {
}
