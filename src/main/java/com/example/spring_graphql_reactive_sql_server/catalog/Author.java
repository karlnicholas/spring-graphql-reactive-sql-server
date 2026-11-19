package com.example.spring_graphql_reactive_sql_server.catalog;

/**
 * One row of {@code dbo.author}. {@code books} is loaded by a GraphQL batch mapper, not stored here.
 */
public record Author(Integer id, String firstName, String lastName) {
}
