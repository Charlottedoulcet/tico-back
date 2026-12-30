-- Marks an account switched off by an admin, apart from is_active (activated by email code).
-- Existing rows get false through the default.
alter table users add column deactivated boolean not null default false;

-- Way back:
--   alter table users drop column deactivated;
