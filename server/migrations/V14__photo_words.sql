-- What is in each photo, for people who hear the website instead of seeing it.
alter table site add column photo_words text not null default '';
alter table extra_photo add column words text not null default '';
