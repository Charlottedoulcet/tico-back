-- Activation codes are now stored as BCrypt hashes. Old plain codes cannot be checked any more,
-- so every row is deleted (tokens are short-lived; users ask for a new code).
delete from activation_tokens;

alter table activation_tokens alter column code type varchar(100);

-- Way back:
--   alter table activation_tokens alter column code type varchar(6);
--   Deleted codes are not recoverable.
