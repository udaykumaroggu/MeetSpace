# Validation report

## Verified in the preparation environment

- Parsed Java 17 syntax of the 23 production and test Java files with the available OpenJDK compiler API.
- Compiled the independent BookingWindow policy with Java source/target level 17, and executed 34 booking time, overlap, duration and normalization checks.
- Parsed Maven POM, both YAML configuration profiles, and 30 Postman request templates with numeric placeholders substituted.
- Parsed the OpenAPI JSON contract and verified its schema references and operation response structures.
- Checked the ZIP archive integrity.

## To verify on the user's machine

Execute mvn test to run the supplied JUnit and MockMvc integration tests using an isolated H2 database and Flyway migration. Execute mvn clean package to produce the JAR. Run the application, then import the collection and verify all 30 requests against port 8082.

The preparation environment lacks Maven and Spring, Flyway, H2 and PostgreSQL dependency JARs. Consequently the full dependency build, schema migration, Hibernate runtime validation, API requests, database concurrency tests, PostgreSQL profile and Docker build were not executed there. Those are local integration checks, not verified results.

The timestamp examples in the README are illustrative; the Postman collection uses dynamically generated future timestamps.
