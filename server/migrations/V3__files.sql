-- Files live in the database, so one backup holds everything and access rules are the same as for the rest.
create table shared_file (
    id           uuid primary key,
    wedding_id   uuid not null references wedding (id) on delete cascade,
    name         text not null check (length(trim(name)) between 1 and 255),
    content_type text not null,
    size         bigint not null,
    content      bytea not null,
    audience     text not null check (audience in ('PLANNER', 'COUPLE', 'EVERYONE')),
    uploaded_at  timestamptz not null default now()
);
create index shared_file_wedding_id on shared_file (wedding_id);
