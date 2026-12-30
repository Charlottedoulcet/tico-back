# Setup

## Environment variables

`.env.example` lists them all. Its values are fake and only meant for local use.

| Variable | Used by | Notes |
| --- | --- | --- |
| `DB_NAME` | Compose | Database created by Compose |
| `DB_USERNAME`, `DB_PASSWORD` | Compose, manual, Render | |
| `DB_URL` | manual, Render | Compose computes its own |
| `JWT_SECRET` | all | Required, at least 32 characters, unique to you |
| `JWT_EXPIRATION` | all | Required |
| `MAILPIT_USER`, `MAILPIT_PASSWORD` | Compose | Protect the local mailbox, which contains reset codes |
| `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM` | manual, Render | If mail fails the app still starts |
| `FRONTEND_URL` | manual, Render | Used in email links |
| `CORS_ALLOWED_ORIGINS` | manual, Render | Comma separated, defaults to `http://localhost:5173` |
| `PORT` | manual, Render | Defaults to `8080` |
| `ADMIN_EMAIL`, `ADMIN_NAME`, `ADMIN_PASSWORD` | all | Optional. Create the first admin, only while no admin exists |
| `DEMO_MODE` | all | `true` by default in Compose, `false` elsewhere |

`docker compose` stops and names the variable when a required one is missing.

The `ADMIN_*` lines are commented out in the example. Set them **before the first start** if you want your own admin: changing them later does not modify an existing one.

## Demo mode

With `DEMO_MODE=true` the first start creates, once, the three demo accounts (`demo-admin@example.com`, `ana@example.com`, `luis@example.com`, public password `demo1234`), labels, tickets and messages. Never enable it on a server reachable from the internet.

🔒 **`DEMO_MODE=false` only stops creating the data. It does not delete demo accounts that already exist**, so anyone could still log in as the demo admin. Before exposing a database that has ever run in demo mode:

- **If you do not need the data (recommended):** run `docker compose down -v` (deletes the volume), then start again with `DEMO_MODE=false` and your `ADMIN_*`.
- **If you must keep the data:** you need an admin of your own. Adding `ADMIN_*` afterwards does not create one, because the demo admin already exists.
  1. Log in with `POST /login` as `demo-admin@example.com`.
  2. Create your admin: `POST /api/users` with `{ "name": "...", "email": "you@example.com", "roles": ["ADMIN"] }`. The activation code arrives in Mailpit (or ask again with `POST /api/activation/resend`).
  3. Activate it with `POST /api/activation/activate` (`email`, `code`, `password`, `confirmPassword`, at least 8 characters). Check that you can log in with it.
  4. From your admin, deactivate the demo admin first: `PATCH /api/users/{id}/active?reassignEmail=you@example.com` (without the parameter it answers 409 while open tickets exist). Then deactivate `ana@example.com` and `luis@example.com`, adding `reassignEmail` with an active employee to keep their open tickets.
  5. Check that `demo1234` no longer works for any of the three.

## Data

Compose stores the database in a Docker volume. `docker compose down` keeps it; `docker compose down -v` erases it. All ports are published on `127.0.0.1` only and PostgreSQL is not exposed.

## Running without Docker

You need Java 21 and PostgreSQL on port 5432 with a database named `tico`.

```bash
cp .env.example .env
```

In `.env`, set `DB_URL`, `DB_USERNAME` and `DB_PASSWORD` to match your PostgreSQL, and `JWT_SECRET` to your own value (`openssl rand -hex 32`). Then:

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

The `dev` profile uses a local mail server on port 1025 without authentication, sends the session cookie `tico_session` without `Secure`, and enables Swagger. Without the flag the production settings apply: STARTTLS required, cookie `__Host-tico_session`, Swagger disabled.

## Database migrations

Flyway applies the scripts in `src/main/resources/db/migration/` at startup, and Hibernate only validates (`ddl-auto=validate`). For a schema change, add the next numbered script.

`V6` (integrity rules) and `V8` (case-insensitive unique email) stop the startup with a `V6 stopped:` / `V8 stopped:` message listing the offending rows. Nothing is deleted: fix them by hand and restart.

## Tests

Tests tagged `docker` (and the `Postgres*IT` ones) start a real PostgreSQL with Testcontainers. The rest run on H2.

## Deploying on Render

The project is a portfolio demo and has no production server. `render.yaml` is a Blueprint you can start from. Its front-end service still points to the original team repository (`TicoFemcoders/tico_frontEnd`), so change `repo` to yours first. Then **New → Blueprint**, connect this repository, and fill in the variables marked `sync: false`:

| Variable | Value |
| --- | --- |
| `DB_URL` | Internal database URL, with `jdbc:postgresql://` instead of `postgres://`, without user or password |
| `MAIL_*`, `MAIL_FROM` | Your SMTP credentials (the server must offer STARTTLS) |
| `ADMIN_EMAIL`, `ADMIN_NAME`, `ADMIN_PASSWORD` | First admin |
| `DEMO_MODE` | Leave it off |
| `FRONTEND_URL`, `CORS_ALLOWED_ORIGINS` | Public URL of the front end |
| `VITE_API_URL` (front service) | Public URL of the back end |

The URLs are only known after the first deploy, so fill them in and deploy once more. `JWT_SECRET` is generated. The health check is `GET /actuator/health`.

Behind the proxy the app reads `X-Forwarded-Proto` and `X-Forwarded-For` (HSTS and per-IP rate limit). Tomcat only trusts them from a private network address (`server.tomcat.remoteip.internal-proxies`), so the proxy must overwrite both headers and keep `Host`.
