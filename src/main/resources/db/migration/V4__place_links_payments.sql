alter table wedding add column place text;

-- Things that live outside the portal, like a Canva mood board.
create table shared_link (
    id         uuid primary key,
    wedding_id uuid not null references wedding (id) on delete cascade,
    title      text not null check (length(trim(title)) > 0),
    url        text not null check (url ~* '^https://'),
    audience   text not null check (audience in ('PLANNER', 'COUPLE', 'EVERYONE'))
);
create index shared_link_wedding_id on shared_link (wedding_id);

-- Paid outside the portal. The planner marks each one received by hand.
create table payment (
    id          uuid primary key,
    wedding_id  uuid not null references wedding (id) on delete cascade,
    title       text not null check (length(trim(title)) > 0),
    amount      numeric(9, 2) not null check (amount > 0),
    due_date    date,
    received_on date
);
create index payment_wedding_id on payment (wedding_id);
