-- Counts password resets; a token is valid only while its sv claim equals this value.
-- Existing rows get 0 through the default.
alter table users add column session_version integer not null default 0;

-- Optimistic lock counter: a stale save of a user (old password hash, roles) is refused.
alter table users add column version bigint not null default 0;

-- Way back:
--   alter table users drop column version;
--   alter table users drop column session_version;
