create table task (
    id         uuid primary key,
    wedding_id uuid not null references wedding (id) on delete cascade,
    title      text not null check (length(trim(title)) between 1 and 200),
    due_date   date,
    for_couple boolean not null,
    done_at    timestamptz
);
create index task_wedding_id on task (wedding_id);

-- Only the planner ever sees these.
create table private_note (
    id         uuid primary key,
    wedding_id uuid not null references wedding (id) on delete cascade,
    body       text not null,
    updated_at timestamptz not null default now()
);
create index private_note_wedding_id on private_note (wedding_id);

-- The draft lives here. What clients see is always the newest row in document_version.
create table document (
    id              uuid primary key,
    wedding_id      uuid not null references wedding (id) on delete cascade,
    title           text not null check (length(trim(title)) between 1 and 200),
    draft           text,
    audience        text not null check (audience in ('PLANNER', 'COUPLE', 'EVERYONE')),
    needs_agreement boolean not null
);
create index document_wedding_id on document (wedding_id);

create table document_version (
    document_id  uuid not null references document (id) on delete cascade,
    number       int not null,
    body         text not null,
    published_at timestamptz not null default now(),
    primary key (document_id, number)
);

-- An agreement belongs to one exact version. No cascade: a document someone agreed to cannot be deleted.
create table agreement (
    document_id uuid not null,
    number      int not null,
    person_id   uuid not null references person (id),
    typed_name  text not null,
    agreed_at   timestamptz not null default now(),
    primary key (document_id, number, person_id),
    foreign key (document_id, number) references document_version (document_id, number)
);
