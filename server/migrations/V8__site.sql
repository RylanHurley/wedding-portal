-- The words, links and photo on the public website. The planner edits them, so none are in this repo.
create table site (
    only_row      boolean primary key default true check (only_row),
    name          text not null check (length(trim(name)) between 1 and 80),
    tagline       text not null default '',
    about         text not null default '',
    email         text not null default '',
    phone         text not null default '',
    instagram     text not null default '',
    facebook      text not null default '',
    tiktok        text not null default '',
    photo         bytea,
    photo_version text not null default ''
);
insert into site (name) values ('Wedding Portal');
