-- Optimistic lock counter: a stale save of a ticket is refused instead of overwriting a colleague's change.
-- Existing rows get 0 through the default.
alter table tickets add column version bigint not null default 0;

-- Way back:
--   alter table tickets drop column version;
