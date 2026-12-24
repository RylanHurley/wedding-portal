-- A person is one sign-in account. Email can change, so the provider's own id is what identifies them.
create table person (
    id         uuid primary key,
    issuer     text not null,
    subject    text not null,
    email      text not null,
    name       text not null,
    created_at timestamptz not null default now(),
    unique (issuer, subject)
);

create table wedding (
    id           uuid primary key,
    name         text not null check (length(trim(name)) between 1 and 120),
    wedding_date date,
    join_code    text not null unique,
    created_at   timestamptz not null default now()
);

-- One row per person per wedding. No role yet means they are waiting and can see nothing.
create table membership (
    id         uuid primary key,
    wedding_id uuid not null references wedding (id) on delete cascade,
    person_id  uuid not null references person (id) on delete cascade,
    role       text check (role in ('COUPLE', 'PARENT', 'WEDDING_PARTY')),
    joined_at  timestamptz not null default now(),
    unique (wedding_id, person_id)
);

create index membership_person_id on membership (person_id);
