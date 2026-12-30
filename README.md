# The test pyramid in Java and Spring Boot

This repository accompanies a series of French-language articles published on the [OCTO blog](https://blog.octo.com).

## Objective

The project is an educational example of the **test pyramid** in a Java and Spring Boot system. It uses a small public-transport domain to show how different test types provide confidence at different costs:

- many fast, isolated unit tests check validation and business rules;
- component tests check Spring MVC, HTTP clients, and persistence adapters in controlled environments;
- contract tests keep the two services' HTTP expectations compatible;
- a smaller integration and end-to-end suite checks the deployed services, PostgreSQL, and real HTTP calls together.

A user searches for public-transport connections and books a selected journey. `journey-booking` owns the booking API and persisted journeys. It calls `connection-lookup`, which adapts the external [transport.opendata.ch](https://transport.opendata.ch/) API. The separation creates realistic controller, service, database, HTTP-client, and service-contract boundaries for the tests.

This is a Java 8-era teaching project based on Spring Boot 2.0.1 and Spring Cloud Finchley. Use JDK 8 for the original build; newer JDKs can be incompatible with its compiler and annotation-processing dependencies.

## Project structure

| Path | Purpose |
| --- | --- |
| `transport-common/` | Shared connection, checkpoint, and location DTOs, validation rules, and Feign JSON encoders/decoders used by both services. |
| `connection-lookup/` | Spring Boot service on port `8080`. Exposes `GET /connections` and calls the external public-transport API. It is the provider in the service contract tests. |
| `journey-booking/` | Spring Boot service on port `8081`. Searches through `connection-lookup`, exposes journey CRUD endpoints, and persists booked journeys with Spring Data JPA, Flyway, and PostgreSQL. |
| `integration-test/` | Failsafe-based integration and end-to-end tests that run against deployed services and a database. This module is intentionally excluded from the root Maven reactor and is run separately. |
| `docker-compose.yml` | Starts PostgreSQL and the two service images, and wires the service and database URLs. |
| `connection-lookup/Dockerfile`, `journey-booking/Dockerfile` | Package each executable Spring Boot JAR in a Java 8 container image. |
| `pom.xml` | Parent Maven project. Its reactor builds `transport-common`, `connection-lookup`, and `journey-booking` in dependency order. |

The main runtime flow is:

```text
client
  -> journey-booking :8081
       -> connection-lookup :8080
            -> transport.opendata.ch
       -> PostgreSQL :5432
```

## How the test pyramid is demonstrated

The repository makes each layer visible through separate tests, tools, and dependency boundaries.

| Level | What it checks | Representative evidence |
| --- | --- | --- |
| **Unit tests** | Domain validation, DTO conversion, and service behavior with collaborators mocked. These are the broad base of fast tests. | `CheckpointValidationTest`, `JourneyServiceTest`, `JourneyTest`, and `JourneyDTOTest`; JUnit, Mockito, and AssertJ. |
| **Component tests** | One application component with controlled dependencies: MVC request/response behavior, Feign serialization, or repository behavior. | `JourneyControllerCompTest` uses MockMvc; `ConnectionLookupClientCompTest` uses WireMock; `JourneyRepositoryH2CompTest` uses H2; `JourneyRepositoryPostgresCompTest` uses PostgreSQL through Testcontainers. |
| **Contract tests** | The HTTP agreement between the connection provider and booking consumer without deploying both services. | `connection-lookup/src/test/resources/contracts/connections.groovy` defines the provider contract; generated tests extend `ContractTestBase`; `ConnectionLookupClientContractTest` consumes the generated Spring Cloud Contract stub. |
| **Integration tests** | A real application client or repository connected to a separately running service or PostgreSQL instance. | `integration-test/src/it/java/.../ConnectionLookupClientIT.java` and `JourneyRepositoryIT.java`. |
| **End-to-end tests** | User-visible HTTP behavior through the deployed `journey-booking` service and its downstream service/database dependencies. This is the narrow top of the pyramid. | `integration-test/src/it/java/.../JourneyBookingE2ET.java`, implemented with Rest Assured. |

The lower levels isolate failures and run with fewer external dependencies. Moving upward exercises more of the assembled system, but requires more infrastructure and takes longer. Spring Cloud Contract is the bridge between those levels: the provider verifies an executable contract and publishes a stub that the consumer checks locally.

## Prerequisites

- JDK 8
- Docker and Docker Compose
- ports `5000`, `5432`, `8080`, and `8081` available

The Maven Wrapper downloads the repository's Maven version, so a separate Maven installation is not required.

## Build and run the tests

### 1. Build the reactor and run unit, component, and contract tests

From the repository root:

```bash
./mvnw clean install
```

This builds the three reactor modules, runs their Surefire tests, generates and verifies the provider contract tests, packages the service JARs, and installs the artifacts and contract stub in the local Maven repository. Some component tests use Testcontainers and therefore require Docker.

The Maven Docker image plugins in the service POMs are commented out, so this command **does not build or push container images**.

### 2. Build the service images

The Compose file expects images named `localhost:5000/transport/connection-lookup` and `localhost:5000/transport/journey-booking`. Start a local registry if one is not already running:

```bash
docker run -d -p 5000:5000 --restart always --name my-registry registry:2
```

Build and push both images:

```bash
docker build \
  --build-arg JAR_FILE=target/connection-lookup-0.0.1-SNAPSHOT-exec.jar \
  -t localhost:5000/transport/connection-lookup \
  connection-lookup

docker push localhost:5000/transport/connection-lookup

docker build \
  --build-arg JAR_FILE=target/journey-booking-0.0.1-SNAPSHOT-exec.jar \
  -t localhost:5000/transport/journey-booking \
  journey-booking
docker push localhost:5000/transport/journey-booking
```

### 3. Start the deployed environment

```bash
docker-compose up -d
```

Docker Compose reads the development database credentials from `.env`, starts PostgreSQL, exposes `connection-lookup` on `8080`, and exposes `journey-booking` on `8081`.

### 4. Run integration and end-to-end tests

With the Compose environment running and the reactor artifacts installed locally:

```bash
./mvnw -f integration-test/pom.xml clean verify
```

Maven Failsafe discovers `*IT` and `*E2ET` classes. These tests use the services at `localhost:8080` and `localhost:8081` and PostgreSQL at `localhost:5432`; they are expected to fail when that environment is not running.

Stop the environment when finished:

```bash
docker-compose down
```
