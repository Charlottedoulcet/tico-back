# API

Swagger UI (`/swagger-ui.html`, `dev` profile) is the detailed reference. This page is the overview.

## Authentication

`POST /login` returns a JWT in the `Authorization` header and in an HttpOnly, SameSite=Lax session cookie (`__Host-tico_session`, or `tico_session` in the `dev` profile). Every failure gives the same 401.

### CSRF

A cookie is sent automatically, so every POST, PUT, PATCH and DELETE authenticated with it must also carry a proof, otherwise it gets 403:

1. `GET /api/auth/csrf` → `{ "headerName": "X-CSRF-TOKEN", "token": "..." }`
2. Send the token in `X-CSRF-TOKEN` on each write.
3. Ask again after a new login.

`Authorization: Bearer` requests, `/login` and public routes do not need it.

## Endpoints

### Session and account

| Method | Endpoint | Access | Description |
| --- | --- | --- | --- |
| POST | `/login` | Public | Log in |
| GET | `/api/auth/me` | Logged in | Current user |
| GET | `/api/auth/csrf` | Logged in | CSRF token of the session |
| POST | `/api/auth/logout` | Logged in | Closes all sessions of the user (204) |
| POST | `/api/auth/password/request` | Public | Ask for a reset code (200 whether the account exists or not) |
| POST | `/api/auth/password/confirm` | Public | Set a new password with the code |
| POST | `/api/activation/activate` | Public | Activate an account with the emailed code |
| POST | `/api/activation/resend` | Public | Send the activation code again (always 200) |

### Tickets

| Method | Endpoint | Access | Description |
| --- | --- | --- | --- |
| POST | `/api/tickets` | Logged in | Create a ticket, with at least one active label |
| GET | `/api/tickets` | Admin | All tickets. Filters: `status`, `unassigned`, `priority`, `labelId`, `assigneeId`, `search` (title or ID: `12`, `TIC-12` or `TICO-12`; only new tickets use `TIC-` in their subject, older ones keep `TICO-`), `page`, `size`, `sort` |
| GET | `/api/tickets/my-tickets` | Logged in | Tickets I created, same filters |
| GET | `/api/tickets/assigned` | Logged in | Tickets assigned to me, same filters |
| GET | `/api/tickets/{id}/detail` | Logged in | One ticket |
| PATCH | `/api/tickets/{id}/assign-admin` | Admin | Assign an active admin |
| PATCH | `/api/tickets/{id}/priority` | Admin | Change priority |
| PATCH | `/api/tickets/{id}/status` | Admin | Change status |
| PATCH | `/api/tickets/{id}/close` | Admin | Close with a message |
| PATCH | `/api/tickets/{id}/reopen` | Logged in | Reopen a closed ticket |
| POST, DELETE | `/api/tickets/{id}/labels/{labelId}` | Admin | Add or remove a label |
| GET, POST | `/api/tickets/{ticketId}/messages` | Logged in | Messages of a ticket |

Ticket changes accept an optional `version`: an outdated one gets 409, so two people cannot silently overwrite each other. Priority, status and close also answer 409 on a closed ticket.

### Labels

| Method | Endpoint | Access | Description |
| --- | --- | --- | --- |
| GET | `/api/labels` | Logged in | All labels (paginated) |
| GET | `/api/labels/active` | Logged in | Active labels |
| GET | `/api/labels/filter?name=` | Logged in | Search by name |
| POST | `/api/labels` | Admin | Create |
| PUT | `/api/labels/{id}` | Admin | Edit |
| PATCH | `/api/labels/{id}/activate`, `/deactivate` | Admin | Enable or disable |

### Users (admin only)

| Method | Endpoint | Description |
| --- | --- | --- |
| POST | `/api/users` | Create a user; `activationEmailSent: false` if the email failed |
| GET | `/api/users`, `/api/users/admins`, `/api/users/{id}` | List or read |
| PUT | `/api/users/{id}` | Edit; removing the admin role is refused while open tickets are assigned |
| PATCH | `/api/users/{id}/active` | Activate or deactivate, with optional ticket reassignment |

### Notifications

| Method | Endpoint | Description |
| --- | --- | --- |
| GET | `/api/notifications`, `/api/notifications/unread` | List (paginated) |
| PUT | `/api/notifications/{id}/read`, `/api/notifications/read-all` | Mark as read |

## Rate limits

Kept in memory: they reset on restart and apply per instance. Blocked requests get 429.

| What | Limit |
| --- | --- |
| Login, same email and IP | 5 attempts in 15 minutes |
| Login, same IP | 20 attempts in 15 minutes |
| Wrong activation or reset code | 5 per code, then ask for a new one |
| Reset requests, and activation resends | 3 per email in 15 minutes each |
| New email counters | 20 per IP in 15 minutes |
| Emails actually sent | 3 per account in 15 minutes (silently skipped after that) |

Account emails are sent after the database commit and on another thread: a slow or broken mail server does not delay or fail the request. There are no retries.
