-- Someone typed a wedding's code after it was used up. The planner sees that until she lets them in or says no.
alter table wedding add column turned_away boolean not null default false;
