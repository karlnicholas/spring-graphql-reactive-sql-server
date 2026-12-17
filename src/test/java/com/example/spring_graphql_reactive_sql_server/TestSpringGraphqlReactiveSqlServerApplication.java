package com.example.spring_graphql_reactive_sql_server;

import org.springframework.boot.SpringApplication;

/**
 * Starts the application on {@code http://localhost:8080} backed by an automatic
 * SQL Server 2025 Docker container (via Testcontainers) and runs Flyway migrations
 * before serving HTTP and GraphQL traffic.
 *
 * <p>Run from IntelliJ or with {@code mvnw spring-boot:test-run}. Stopping the process
 * automatically stops and removes the Docker container.
 */
public class TestSpringGraphqlReactiveSqlServerApplication {

	public static void main(String[] args) {
		SpringApplication.from(SpringGraphqlReactiveSqlServerApplication::main)
			.with(TestcontainersConfiguration.class)
			.run(args);
	}

}
