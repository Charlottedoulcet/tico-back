-- Emails are unique ignoring case. PostgreSQL only (function index), tested with Testcontainers.
-- Existing duplicates are never changed: the migration stops and lists them, to be fixed by hand.
do $$
declare
    duplicates text;
begin
    select string_agg(email, ', ' order by lower(email), email) into duplicates
    from users u
    where exists (select 1 from users o where o.id <> u.id and lower(o.email) = lower(u.email));

    if duplicates is not null then
        raise exception 'V8 stopped: these emails differ only by case: %', duplicates;
    end if;
end $$;

create unique index users_lower_email_key on users (lower(email));

-- Way back: drop index users_lower_email_key;
