-- Only the planner and the couple get into a wedding, so there are no roles to hand out.
-- Anyone who was waiting, a parent or in the wedding party loses access before the role goes away.
delete from membership where role is distinct from 'COUPLE';
alter table membership drop column role;

update document set audience = 'COUPLE' where audience = 'EVERYONE';
update shared_file set audience = 'COUPLE' where audience = 'EVERYONE';
update shared_link set audience = 'COUPLE' where audience = 'EVERYONE';
alter table document drop constraint document_audience_check, add check (audience in ('PLANNER', 'COUPLE'));
alter table shared_file drop constraint shared_file_audience_check, add check (audience in ('PLANNER', 'COUPLE'));
alter table shared_link drop constraint shared_link_audience_check, add check (audience in ('PLANNER', 'COUPLE'));

-- How many more people the join code lets in. A forwarded code stops working once the couple is in.
alter table wedding add column open_spots int not null default 2 check (open_spots >= 0);
update wedding w set open_spots = greatest(0, 2 - (select count(*) from membership m where m.wedding_id = w.id));
