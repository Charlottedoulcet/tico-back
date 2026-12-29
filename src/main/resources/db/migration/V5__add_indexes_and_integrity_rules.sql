-- Adds the missing indexes, foreign keys and uniqueness rules.
-- Data that already breaks a rule stops the migration: nothing is deleted or merged,
-- fix the rows by hand and start the application again.
-- No down script: the way back is restoring a backup.

do $$
declare
    bad text;
begin
    select string_agg(m.id::text, ', ' order by m.id) into bad
    from ticket_message m
    where not exists (select 1 from tickets t where t.id = m.ticket_id);
    if bad is not null then
        raise exception 'V5 stopped: ticket_message rows point to a missing ticket (ids: %)', bad;
    end if;

    select string_agg(m.id::text, ', ' order by m.id) into bad
    from ticket_message m
    where m.recipient_id is not null
      and not exists (select 1 from users u where u.id = m.recipient_id);
    if bad is not null then
        raise exception 'V5 stopped: ticket_message rows point to a missing recipient (ids: %)', bad;
    end if;

    select string_agg(distinct d.user_id::text, ', ') into bad
    from (select user_id from user_roles where role is not null
          group by user_id, role having count(*) > 1) d;
    if bad is not null then
        raise exception 'V5 stopped: user_roles holds the same role twice (user_id: %)', bad;
    end if;

    select string_agg(l.id::text, ', ' order by l.id) into bad
    from labels l
    where exists (select 1 from labels o where o.id <> l.id and lower(o.name) = lower(l.name));
    if bad is not null then
        raise exception 'V5 stopped: labels names differ only by capital letters (ids: %)', bad;
    end if;
end $$;

-- RESTRICT: a ticket or user with messages cannot be deleted, so no message disappears silently.
alter table ticket_message
    add constraint ticket_message_ticket_id_fkey foreign key (ticket_id) references tickets on delete restrict;
alter table ticket_message
    add constraint ticket_message_recipient_id_fkey foreign key (recipient_id) references users on delete restrict;

alter table user_roles
    add constraint user_roles_user_id_role_key unique (user_id, role);

create unique index labels_lower_name_key on labels (lower(name));

-- PostgreSQL does not index foreign key columns by itself.
-- user_roles.user_id is covered by the unique constraint above.
create index tickets_created_by_idx on tickets (created_by);
create index tickets_assigned_to_idx on tickets (assigned_to);
create index tickets_status_idx on tickets (status);
create index tickets_created_at_idx on tickets (created_at);
create index ticket_labels_ticket_id_idx on ticket_labels (ticket_id);
create index ticket_message_ticket_id_created_at_idx on ticket_message (ticket_id, created_at);
create index ticket_message_recipient_id_is_read_created_at_idx on ticket_message (recipient_id, is_read, created_at);
create index ticket_message_author_id_idx on ticket_message (author_id);
create index activation_tokens_user_id_idx on activation_tokens (user_id);
