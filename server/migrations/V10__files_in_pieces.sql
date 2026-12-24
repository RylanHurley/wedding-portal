-- A file is kept as numbered pieces, so neither saving nor opening a big one ever needs all of it in memory.
create table file_piece (
    file_id uuid not null references shared_file (id) on delete cascade,
    number  int not null,
    content bytea not null,
    primary key (file_id, number)
);
alter table file_piece alter column content set storage external;

insert into file_piece (file_id, number, content)
select f.id, n, substring(f.content from n * 524288 + 1 for 524288)
from shared_file f, generate_series(0, (greatest(f.size, 1) - 1)::int / 524288) n;

alter table shared_file drop column content;
