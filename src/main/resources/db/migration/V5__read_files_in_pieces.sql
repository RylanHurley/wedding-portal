-- Stored without compression, so reading one piece of a big file doesn't unpack all of it.
alter table shared_file alter column content set storage external;
