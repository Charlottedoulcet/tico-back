-- Counts wrong or expired code tries per token (a token is refused from 5 on).
-- Existing rows get 0 through the default.
alter table activation_tokens
    add column failed_attempts integer not null default 0;

alter table activation_tokens
    add constraint activation_tokens_failed_attempts_check check (failed_attempts >= 0);

-- Way back:
--   alter table activation_tokens drop column failed_attempts;
-- (dropping the column also drops its check constraint)
