# Test pyramid with Java and Spring Boot

This repository is the sample application for a series of French-language articles published on the [OCTO Technology blog](https://blog.octo.com/).

## Objective

The project demonstrates how the **test pyramid** can be applied to a small Java and Spring Boot system. A public-transport use case provides realistic boundaries without hiding the testing techniques behind a large business domain:

- `connection-lookup` obtains timetable connections from [transport.opendata.ch](https://transport.opendata.ch/).
- `journey-booking` searches through that service and stores booked journeys in PostgreSQL.
- Tests progress from fast, isolated Java tests to component, contract, integration, and end-to-end tests against deployed services.

The repository is an educational sample built on Java 8 and Spring Boot 2.0-era dependencies. It is not intended as a production-ready transport-booking platform.

## Architecture

```text
                                      +-------------------------+
                                      | transport.opendata.ch   |
                                      +------------+------------+
                                                   ^
                                                   |
+--------+       HTTP :8081       +----------------+--+       HTTP :8080       +-------------------+
| Client +----------------------->+ journey-booking +------------------------>+ connection-lookup |
+--------+                        +---------+---------+                         +-------------------+
                                           |
                                           | JPA / Flyway
                                           v
                                  +--------+--------+
                                  | PostgreSQL      |
                                  +-----------------+
```

`transport-common` supplies the shared connection DTOs and Feign JSON encoders/decoders used by both services. `journey-booking` also uses a Hystrix fallback: when connection lookup fails, the search returns an empty connection list.

The main HTTP endpoints are:

| Service | Endpoint | Purpose |
| --- | --- | --- |
| Connection Lookup | `GET /connections?from={station}&to={station}` | Query the external timetable API |
| Journey Booking | `GET /journeys/search?from={station}&to={station}` | Search through Connection Lookup |
| Journey Booking | `GET /journeys` and `GET /journeys/{id}` | List or retrieve booked journeys |
| Journey Booking | `POST /journeys` | Book a journey |
| Journey Booking | `PUT /journeys/{id}` | Replace a booked journey |
| Journey Booking | `DELETE /journeys/{id}` | Delete a booked journey |

## Project structure

```text
.
|-- pom.xml                         # Parent Maven reactor
|-- transport-common/               # Shared DTOs, validation, and JSON support
|-- connection-lookup/              # Spring Boot adapter for transport.opendata.ch
|   `-- src/test/resources/contracts/ # Provider contracts and response fixtures
|-- journey-booking/                # Spring Boot journey API and PostgreSQL persistence
|   |-- src/main/resources/db/migration/ # Flyway schema migration
|   `-- src/test/                   # Unit, MVC, repository, client, and contract tests
|-- integration-test/               # Tests against the running environment
|-- docker-compose.yml              # PostgreSQL and both deployed services
|-- .gitlab-ci.yml                  # Historical GitLab CI configuration
`-- buildspec.yml                    # Historical AWS CodeBuild configuration
```

The root Maven reactor builds these modules in order:

1. `transport-common`
2. `connection-lookup`
3. `journey-booking`

`integration-test` is intentionally excluded from the reactor. Run it separately after the services and database are available.

## How the repository demonstrates the test pyramid

| Level | What it verifies | Representative examples |
| --- | --- | --- |
| Unit | Domain mapping, validation, and business behavior with no Spring context | `JourneyServiceTest`, `JourneyTest`, `JourneyDTOTest`, `CheckpointValidationTest` |
| Component | One application boundary with nearby dependencies replaced or embedded | `JourneyControllerCompTest` with MockMvc, `ConnectionLookupClientCompTest` with WireMock, and repository tests with H2 or Testcontainers PostgreSQL |
| Contract | Compatibility between the provider and its consumer without deploying both services | `connection-lookup/src/test/resources/contracts/connections.groovy` generates provider verification and stubs consumed by `ConnectionLookupClientContractTest` |
| Integration | A client or repository against a real running dependency | `ConnectionLookupClientIT` calls the deployed lookup service; `JourneyRepositoryIT` checks the running PostgreSQL database |
| End to end | The complete HTTP path through deployed services and persistence | `JourneyBookingE2ET` exercises journey search and database-backed retrieval through port `8081` |

The important demonstrations are the boundaries between levels:

- **Fast feedback at the base:** JUnit, Mockito, and AssertJ isolate business rules and mappings.
- **Focused Spring tests:** MockMvc verifies HTTP behavior without starting the whole system.
- **Database fidelity:** the same repository contract is exercised with H2 and with PostgreSQL in Testcontainers.
- **Consumer/provider safety:** Spring Cloud Contract generates provider tests and reusable consumer stubs from one contract.
- **Controlled external calls:** WireMock tests the Feign client without calling the public timetable API.
- **Deployed-system confidence:** the separate integration module checks actual service, database, and cross-service behavior only after the environment is running.

## Prerequisites

- JDK 8
- Docker with Docker Compose
- A shell capable of running the included Maven Wrapper (`./mvnw`)
- Internet access when running timetable lookup and end-to-end tests

The repository contains local demonstration database credentials in `.env`. Do not reuse them outside a disposable development environment.

## Build and run the tests in the Maven reactor

From the repository root:

```bash
./mvnw clean install
```

This builds the three reactor modules and runs their unit, component, and contract tests. Docker must be available because the PostgreSQL component test uses Testcontainers.

The command creates executable service JARs, but it **does not currently build Docker images**: the Dockerfile Maven plugins in both service POMs are commented out.

## Run the complete environment

### 1. Start a local Docker registry

This is a one-time setup. If a registry named `transport-registry` already exists, start that container instead of creating it again.

```bash
docker run -d -p 5000:5000 --restart always --name transport-registry registry:2
```

### 2. Build and publish the service images

Run these commands after `./mvnw clean install`:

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

These tags match the images declared in `docker-compose.yml`.

### 3. Start PostgreSQL and both services

```bash
docker-compose up -d
```

The environment exposes:

- Connection Lookup: `http://localhost:8080`
- Journey Booking: `http://localhost:8081`
- PostgreSQL: `localhost:5432`

### 4. Run deployed integration and end-to-end tests

```bash
./mvnw clean verify -f integration-test/pom.xml
```

The integration module expects the Compose environment to be running. Its end-to-end lookup test also calls the public `transport.opendata.ch` API through both services.

### 5. Stop the environment

```bash
docker-compose down
```

## Useful focused test commands

Run one reactor module and the modules it depends on:

```bash
./mvnw -pl transport-common -am test
./mvnw -pl connection-lookup -am test
./mvnw -pl journey-booking -am test
```

Run a single test class:

```bash
./mvnw -pl journey-booking -am -Dtest=JourneyServiceTest test
```
