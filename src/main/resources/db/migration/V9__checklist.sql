-- The same steps for every new wedding. The planner edits this list; each wedding gets its own copy.
create table checklist_item (
    id         uuid primary key,
    title      text not null check (length(trim(title)) between 1 and 200),
    amount     int check (amount between 1 and 999),
    unit       text check (unit in ('DAYS', 'WEEKS', 'MONTHS')),
    for_couple boolean not null,
    check ((amount is null) = (unit is null))
);
insert into checklist_item (id, title, amount, unit, for_couple) values
    (gen_random_uuid(), 'Set the budget', 12, 'MONTHS', true),
    (gen_random_uuid(), 'Draft the guest list', 12, 'MONTHS', true),
    (gen_random_uuid(), 'Book the venue', 12, 'MONTHS', false),
    (gen_random_uuid(), 'Book the photographer', 10, 'MONTHS', false),
    (gen_random_uuid(), 'Book the caterer', 10, 'MONTHS', false),
    (gen_random_uuid(), 'Book the florist', 9, 'MONTHS', false),
    (gen_random_uuid(), 'Book the music', 9, 'MONTHS', false),
    (gen_random_uuid(), 'Choose the wedding party', 9, 'MONTHS', true),
    (gen_random_uuid(), 'Choose what you''re wearing', 8, 'MONTHS', true),
    (gen_random_uuid(), 'Send save-the-dates', 8, 'MONTHS', true),
    (gen_random_uuid(), 'Hold hotel rooms for guests', 8, 'MONTHS', false),
    (gen_random_uuid(), 'Choose who marries you', 6, 'MONTHS', true),
    (gen_random_uuid(), 'Book hair and makeup', 6, 'MONTHS', false),
    (gen_random_uuid(), 'Order the cake', 6, 'MONTHS', false),
    (gen_random_uuid(), 'Book transportation', 5, 'MONTHS', false),
    (gen_random_uuid(), 'Order the invitations', 4, 'MONTHS', true),
    (gen_random_uuid(), 'Plan the rehearsal dinner', 4, 'MONTHS', true),
    (gen_random_uuid(), 'Buy the rings', 3, 'MONTHS', true),
    (gen_random_uuid(), 'Choose the menu', 3, 'MONTHS', true),
    (gen_random_uuid(), 'Mail the invitations', 2, 'MONTHS', true),
    (gen_random_uuid(), 'Draft the wedding day timeline', 2, 'MONTHS', false),
    (gen_random_uuid(), 'Get the marriage license', 1, 'MONTHS', true),
    (gen_random_uuid(), 'Send the final guest count', 3, 'WEEKS', true),
    (gen_random_uuid(), 'Go to the final fitting', 2, 'WEEKS', true),
    (gen_random_uuid(), 'Finish the seating chart', 2, 'WEEKS', true),
    (gen_random_uuid(), 'Confirm every vendor', 2, 'WEEKS', false),
    (gen_random_uuid(), 'Send vendors the final timeline', 1, 'WEEKS', false),
    (gen_random_uuid(), 'Pack the day-of kit', 2, 'DAYS', false),
    (gen_random_uuid(), 'Run the rehearsal', 1, 'DAYS', false);

-- How long before the wedding a to-do is due, so its date can follow the wedding's. Empty once she picks a date herself.
alter table task
    add column from_checklist boolean not null default false,
    add column before_amount int,
    add column before_unit text,
    add check ((before_amount is null) = (before_unit is null));
