package com.example.spring_graphql_reactive_sql_server;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Reactive GraphQL catalog. Queries and mutations run through WebFlux.
 * SQL runs through the mssqllib R2DBC driver. Flyway applies the schema at startup.
 */
@SpringBootApplication
public class SpringGraphqlReactiveSqlServerApplication {

	public static void main(String[] args) {
		SpringApplication.run(SpringGraphqlReactiveSqlServerApplication.class, args);
	}

}
