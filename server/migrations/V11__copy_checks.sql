-- When the copies at another company were last made and last tested. ops/copies writes it, /health/copies reads it.
create table copy_check (
    what text primary key check (what in ('minute', 'nightly', 'restored')),
    at   timestamptz not null
);
