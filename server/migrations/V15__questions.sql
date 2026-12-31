-- What the planner asks a couple as things come up. Either of the two can answer, and the answer stays here.
create table question (
    id          uuid primary key,
    wedding_id  uuid not null references wedding (id) on delete cascade,
    words       text not null check (length(trim(words)) between 1 and 2000),
    asked_at    timestamptz not null default now(),
    answer      text,
    answered_by uuid references person (id) on delete set null,
    answered_at timestamptz,
    check ((answer is null) = (answered_at is null))
);
create index question_wedding_id on question (wedding_id);
