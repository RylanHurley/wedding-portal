-- One person, however they sign in. Every email here was confirmed by Google or by a code we sent.
create table identity (
    issuer    text not null,
    subject   text not null,
    person_id uuid not null references person (id) on delete cascade,
    primary key (issuer, subject)
);
insert into identity (issuer, subject, person_id) select issuer, subject, id from person;
alter table person drop column issuer, drop column subject;
create unique index person_email on person (lower(email));

-- One row per signed-in device. Only a fingerprint of the cookie is kept, so this table can't be used to sign in.
create table sign_in (
    token_hash   text primary key,
    person_id    uuid not null references person (id) on delete cascade,
    google_email text, -- only when they came through Google, which the planner's side needs
    created_at   timestamptz not null default now()
);
create index sign_in_person_id on sign_in (person_id);

create table email_code (
    id         uuid primary key,
    email      text not null,
    name       text,
    code_hash  text not null,
    sent       boolean not null,
    tries      int not null default 0,
    expires_at timestamptz not null
);

-- What someone tried lately, to slow down guessing. Rows are deleted after a day.
create table attempt (
    action text not null,
    who    text not null,
    at     timestamptz not null default now()
);
create index attempt_who on attempt (action, who, at);
create index attempt_at on attempt (at);
