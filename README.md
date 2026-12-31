# The test pyramid in Java and Spring Boot

This repository is an executable companion to a series of French-language articles published on the [OCTO blog](https://blog.octo.com). It uses a small railway journey-booking system to show how different test levels work together in a Java and Spring Boot application.

## Objectives

The project is designed to:

- demonstrate a practical test pyramid, from fast isolated unit tests to a small number of deployed-system tests;
- show where component, consumer/provider contract, integration, and end-to-end tests fit between those two ends;
- illustrate test boundaries around HTTP clients, Spring MVC controllers, persistence, shared transport DTOs, and service-to-service calls;
- make the cost and confidence of each test level visible in one runnable example.

The business domain keeps the example concrete: clients can search public-transport connections and create, read, update, or cancel journeys. This is a teaching project, not a production booking platform. It intentionally omits concerns such as users, authentication, payments, fares, and seat inventory.

## Project structure

The repository is a multi-module Maven project:

| Path | Responsibility | Notable test role |
| --- | --- | --- |
| `transport-common/` | Shared connection DTOs, validation rules, and Feign JSON codecs used by both services. | Fast validation tests. |
| `connection-lookup/` | Spring Boot service on port `8080`. It exposes connection searches and adapts calls to `transport.opendata.ch`. | Provider-side Spring Cloud Contract tests. |
| `journey-booking/` | Spring Boot service on port `8081`. It exposes the journey API, calls `connection-lookup`, and persists journeys through JPA/Flyway. | Unit, MVC, persistence, HTTP-client component, and consumer contract tests. |
| `integration-test/` | Separate Maven module containing tests that target the running services and database. | Integration and end-to-end tests. |
| `docker-compose.yml` | Starts PostgreSQL and both Spring Boot services. | Provides the deployed environment for the top of the pyramid. |
| `pom.xml` | Parent build for the shared library and two services. | Runs their unit, component, and contract tests; it deliberately excludes `integration-test`. |

At runtime, requests flow through the system as follows:

```text
Client -> journey-booking -> connection-lookup -> transport.opendata.ch
              |
              +-> PostgreSQL
```

`journey-booking` owns the public journey API and persistence. `connection-lookup` isolates it from the external transport API. `transport-common` supplies the DTO contract shared by the two services.

## How the project demonstrates the test pyramid

The repository uses more than a simple unit-versus-end-to-end split. Each layer answers a different question while keeping slower, broader tests less numerous.

| Layer | What it verifies | Representative examples | Main collaborators |
| --- | --- | --- | --- |
| **Unit tests** | Validation, mapping, domain rules, service orchestration, and controller behavior in isolation. | `CheckpointValidationTest`, `JourneyTest`, `JourneyDTOTest`, `JourneyServiceTest`, `JourneyControllerTest` | JUnit, Mockito, AssertJ |
| **Component tests** | One technical component with realistic framework or infrastructure behavior. | `JourneyControllerCompTest`, `JourneyRepositoryH2CompTest`, `JourneyRepositoryPostgresCompTest`, `ConnectionLookupClientCompTest` | Spring Boot Test, MockMvc, H2, Testcontainers, WireMock |
| **Contract tests** | Agreement between `journey-booking` as consumer and `connection-lookup` as provider without starting the complete system. | `connections.groovy`, `ContractTestBase`, `ConnectionLookupClientContractTest` | Spring Cloud Contract and generated stubs |
| **Integration tests** | A real boundary in the running environment, such as the booking service calling another service or PostgreSQL. | `ConnectionLookupClientIT`, `JourneyRepositoryIT` | RestAssured, running services, PostgreSQL |
| **End-to-end tests** | A user-visible journey-booking flow across the deployed system. | `JourneyBookingE2ET` | RestAssured and the Docker Compose environment |

The lower layers live beside their modules under `src/test` and run in the root Maven reactor. The integration and end-to-end tests live under `integration-test/src/it`; they are intentionally outside the root reactor because they require the deployed environment.

This separation highlights the intended pyramid:

1. Keep most checks fast and local with unit tests.
2. Add focused component tests at framework and infrastructure boundaries.
3. Protect the service-to-service API with consumer/provider contracts.
4. Reserve fewer integration and end-to-end tests for behavior that only a running system can prove.

## Prerequisites

The project uses an older, Java 8-era stack. Install:

- JDK 8;
- Docker;
- Docker Compose (`docker-compose` in the commands below).

Use the included Maven Wrapper, so a separate Maven installation is not required.

## Build and run the lower test layers

From the repository root, run:

```bash
./mvnw clean install
```

This builds `transport-common`, `connection-lookup`, and `journey-booking`, and runs their unit, component, and contract tests. Some component tests use Docker through Testcontainers.

The Docker image plugins in the module POM files are commented out, so the Maven build creates executable jars but does not create container images. Build the images expected by `docker-compose.yml` explicitly:

```bash
docker build \
  --build-arg JAR_FILE=target/connection-lookup-0.0.1-SNAPSHOT-exec.jar \
  -t localhost:5000/transport/connection-lookup \
  connection-lookup

docker build \
  --build-arg JAR_FILE=target/journey-booking-0.0.1-SNAPSHOT-exec.jar \
  -t localhost:5000/transport/journey-booking \
  journey-booking
```

The tags include `localhost:5000`, but a registry is not required when Docker Compose uses images already present in the same local Docker daemon.

Start PostgreSQL and both services:

```bash
docker-compose up
```

The repository's `.env` file supplies the development database credentials used by Docker Compose. The services are then available at:

- connection lookup: `http://localhost:8080`;
- journey booking: `http://localhost:8081`.

## Run integration and end-to-end tests

Keep the Docker Compose environment running, then open another terminal at the repository root and run:

```bash
./mvnw clean verify -f integration-test/pom.xml
```

This separate command compiles and executes the `*IT` and `*E2ET` classes under `integration-test/src/it` against the running environment. It is not part of the root `./mvnw clean install` command.

Stop the environment when finished:

```bash
docker-compose down
```
