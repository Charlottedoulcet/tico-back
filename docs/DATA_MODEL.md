# Data model

```mermaid
erDiagram
    users ||--o{ user_roles : has
    users ||--o{ activation_tokens : receives
    users ||--o{ tickets : creates
    users |o--o{ tickets : "is assigned"
    tickets ||--o{ ticket_message : has
    users ||--o{ ticket_message : writes
    tickets ||--o{ ticket_labels : has
    labels ||--o{ ticket_labels : tags
```

| Table | Worth knowing |
| --- | --- |
| `users` | Unique email (case-insensitive), BCrypt password, `isActive` false until activation, `deactivated` when an admin disables the account |
| `user_roles` | `ADMIN` or `EMPLOYEE` |
| `activation_tokens` | Type `ACTIVATION` or `RESET`, code stored as a BCrypt hash, expires after 30 minutes, counts failed attempts |
| `tickets` | Status `OPEN`, `IN_PROGRESS`, `CLOSED`; priority `LOW` to `CRITICAL`; `emailSubject` is `[TIC-{id}] {title}`; `version` for optimistic locking |
| `ticket_message` | Author, recipient and read flag; also drives notifications |
| `labels` | Unique name, hex colour, can be deactivated |
