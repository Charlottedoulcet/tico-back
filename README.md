# TICO — IT ticketing system (backend)

<img src="src/main/resources/images/logoTico.png" alt="TICO logo" width="160">

TICO ("Tickets CoHispania") is an internal IT support tool that centralises IT support requests. Our team built it for CoHispania as our bootcamp final project. It is not in production there yet; that is expected in early 2027. Employees open tickets and follow them; admins assign, prioritise, answer and close them. Every ticket keeps one email thread (`[TIC-{id}] {title}`).

This repository is the REST API. The web app is in [tico-front](https://github.com/Charlottedoulcet/tico-front).

**Demo video** (1 min 38), also [on YouTube](https://youtu.be/R5T-vnOLpLM):

https://github.com/user-attachments/assets/275ca5e1-619e-4d6c-b65d-3ba6d5fc5465

## Screenshots

| Admin: all tickets | Ticket detail |
| --- | --- |
| ![All tickets](docs/screenshots/all-tickets.png) | ![Ticket detail](docs/screenshots/ticket-detail.png) |

| Employee: my tickets | Mobile |
| --- | --- |
| ![My tickets](docs/screenshots/employee.png) | <img src="docs/screenshots/mobile.png" alt="Mobile view" width="260"> |

## Run it with one command

You only need Docker. Clone both repositories side by side:

```bash
git clone https://github.com/Charlottedoulcet/tico-back.git tico-back
git clone https://github.com/Charlottedoulcet/tico-front.git tico-front
cd tico-back
cp .env.example .env
```

Fill in `JWT_SECRET` (`openssl rand -hex 32`) and `MAILPIT_PASSWORD` (any password of yours) in `.env`, then:

```bash
docker compose up --build
```

To create your own admin, also set `ADMIN_EMAIL`, `ADMIN_NAME` and `ADMIN_PASSWORD` in `.env` before the first start.

| Service | Address |
| --- | --- |
| Web app | http://localhost:5173 (use `localhost`, not `127.0.0.1`) |
| API documentation (Swagger) | http://localhost:8080/swagger-ui.html |
| Mailbox with every email sent (Mailpit) | http://localhost:8025 (`MAILPIT_USER` / `MAILPIT_PASSWORD`) |

Demo accounts, all with the password `demo1234`:

| Email | Role |
| --- | --- |
| `demo-admin@example.com` | Admin |
| `ana@example.com` | Employee |
| `luis@example.com` | Employee |

> ⚠️ Local use only: the password is public. Before putting a database online, read [demo mode](docs/SETUP.md#demo-mode).

## Features

- Accounts created by an admin and activated with an emailed code, password reset
- Two roles (admin, employee) enforced on every endpoint
- Tickets with status, priority, labels, assignment, closing message and reopening
- Messages on each ticket, in-app notifications and threaded emails
- User and label management, search, filters and pagination
- Session in an HttpOnly cookie with CSRF protection, rate limits on login and codes

## Architecture

```mermaid
flowchart LR
    U[Browser] -->|loads the app| F["React app<br/>nginx :5173"]
    U -->|REST, session cookie + CSRF| B["Spring Boot API<br/>:8080"]
    B -->|JPA, Flyway| D[("PostgreSQL 16")]
    B -->|SMTP| M["Mailpit<br/>:8025"]
```

The API is layered: controller → service → repository, with DTOs mapped by MapStruct.

```mermaid
flowchart LR
    C["Controller<br/>HTTP, validation"] --> S["Service<br/>business rules"] --> R["Repository<br/>Spring Data JPA"] --> D[(PostgreSQL)]
    S -. event after commit .-> E["EmailService<br/>async"]
```

**Is it MVC?** Partly. The API keeps the controller and the model of Spring MVC, but it has no view: it returns JSON and the React app renders it.

### Design decisions

| Decision | Why | Trade-off |
| --- | --- | --- |
| Layered monolith | One small app and a small team: each layer has one job and business rules are testable without HTTP | A feature touches several folders; the whole API scales and ships as one block |
| DTOs + MapStruct | Entities and password hashes never leak into the API, which can change apart from the database | More classes and mappers to maintain |
| JWT in an HttpOnly cookie | No server session to store, and JavaScript cannot read the token | Cookies need CSRF protection, and a signed token is harder to revoke than a server session |
| Emails sent through events, after commit, asynchronously | A rolled back change sends no email, and the request does not wait for the mail server | No queue: an email that fails is not sent again |
| Optimistic locking (`@Version`) | Two admins cannot silently overwrite each other's change | The second one gets a 409 and has to reload |
| Flyway migrations | The database schema is versioned with the code | Every schema change needs a new script |
| Rate limiting in memory | No extra service to run | Works for a single instance; counters reset on restart |

## Tech stack

Java 21 · Spring Boot 3.5 · Spring Security + JWT · Spring Data JPA · PostgreSQL · Flyway · MapStruct · Lombok · springdoc-openapi · JUnit 5 · Mockito · Testcontainers · Docker

```
src/main/java/com/femcoders/tico/
├── config/       CORS, Swagger, demo data, first admin (AdminInitializer.java)
├── controller/   REST endpoints
├── service/      business rules, emails, notifications
├── repository/   database access
├── entity/  dto/  mapper/  enums/
├── security/     JWT, session cookie, CSRF
├── scheduler/    expired token cleanup
└── exception/    one error format for the whole API
src/main/resources/db/migration/   Flyway scripts
```

## The team project

Built as the final project of the **FemCoders Bootcamp, 7–29 April 2026**, by a team of six.

| Role | Name | GitHub | LinkedIn |
| --- | --- | --- | --- |
| Product Owner | Leonela Rivas | [@Leonela88](https://github.com/Leonela88) | [LinkedIn](https://www.linkedin.com/in/leonela-rivas-28a706246/) |
| Scrum Master | Ingrid Lopez | [@Nuclea88](https://github.com/Nuclea88) | [LinkedIn](https://www.linkedin.com/in/ingrid-lopez-poveda/) |
| Developer | Anna Costa | [@annahico](https://github.com/annahico) | [LinkedIn](https://www.linkedin.com/in/annahico/) |
| Developer | Maria Jose Ozta | [@majoz-t](https://github.com/majoz-t) | [LinkedIn](https://www.linkedin.com/in/maria-jose-ozta) |
| Developer | Sukaina Hadani | [@sukisu91-alt](https://github.com/sukisu91-alt) | [LinkedIn](https://www.linkedin.com/in/sukaina-hadani-97161b394) |
| Developer | Marie-Charlotte Doulcet | [@Charlottedoulcet](https://github.com/Charlottedoulcet) | [LinkedIn](https://www.linkedin.com/in/marie-charlottedoulcet/) |

## My part (Marie-Charlotte Doulcet)

**During the bootcamp, backend:**

- Account activation and password reset, with single-use codes and token cleanup
- HTML email service: ticket created, updated, new message, reopened
- In-app notifications, ticket status changes and reopening
- A security pass: role checks on endpoints, ticket ownership, escaped email content, rate limit on password reset, masked emails in logs
- User deactivation instead of deletion, with ticket reassignment
- Unit tests and the integration tests of the main flows

**After the bootcamp, on my own:** I took the project further: stricter authentication (HttpOnly cookie, CSRF, rate limits), database integrity rules and migrations, concurrency fixes, CI, the one-command Docker install and the demo mode. I did this with my own "software factory", a pipeline of AI agents: I write and prioritise the tickets, the agents build and review them, and I review and merge the result.

## Tests

```bash
./mvnw verify                          # everything, needs Docker (Testcontainers)
./mvnw verify -DexcludedGroups=docker  # without Docker
```

## More documentation

- [Setup: environment variables, demo mode, running without Docker](docs/SETUP.md)
- [API: endpoints, authentication, rate limits](docs/API.md)
- [Data model](docs/DATA_MODEL.md)
