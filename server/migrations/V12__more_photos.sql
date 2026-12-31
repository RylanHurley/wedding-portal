-- Three more places for a photo on the public website. The main one stays where it was, so the version before this
-- one still works if it has to come back.
create table extra_photo (
    spot    text primary key check (spot in ('ABOUT', 'WIDE', 'TALL')),
    content bytea not null,
    version text not null
);
