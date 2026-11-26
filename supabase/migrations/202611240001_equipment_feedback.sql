begin;
create table public.pens_equipment_photos (
    equipment_id bigint primary key references public.pens_equipment(id),
    jpeg bytea not null check(octet_length(jpeg) between 4 and 786432 and substring(jpeg from 1 for 3)=decode('ffd8ff','hex'))
);
alter table public.pens_equipment_photos enable row level security;
revoke all on public.pens_equipment_photos from public, anon, authenticated;

create function public.pens_equipment_photo(p_id bigint) returns text
language sql stable security definer set search_path='' as $$
    select encode(coalesce(
        (select jpeg from public.pens_equipment_photos where equipment_id=p_id),
        (select p.jpeg from public.pens_reports r join public.pens_report_photos p on p.report_id=r.id
         where r.equipment_id=p_id order by r.id limit 1)
    ),'base64') where exists(select 1 from public.pens_profiles where user_id=auth.uid())
$$;

create function public.pens_review_report(p_id bigint,p_expected text,p_next text,p_note text,
    p_final_condition text,p_final_available boolean,p_photo text) returns void
language plpgsql security definer set search_path='' as $$
begin
    -- The existing transition checks the admin role and locks the report.
    perform public.pens_advance_report(p_id,p_expected,p_next,p_note,p_final_condition,p_final_available);
    if p_photo is not null then
        if length(p_photo)>1048576 then raise exception 'Foto terlalu besar'; end if;
        insert into public.pens_equipment_photos(equipment_id,jpeg)
            select equipment_id,decode(p_photo,'base64') from public.pens_reports where id=p_id
            on conflict(equipment_id) do update set jpeg=excluded.jpeg;
    end if;
end;
$$;

create table public.pens_feedback (
    id bigint generated always as identity primary key,
    sender_id uuid references auth.users(id) on delete set null,
    sender text not null, message text not null check(length(btrim(message)) between 1 and 2000),
    at timestamptz not null default clock_timestamp()
);
alter table public.pens_feedback enable row level security;
revoke all on public.pens_feedback from public,anon,authenticated;
grant select on public.pens_feedback to authenticated;
create policy feedback_admin_read on public.pens_feedback for select to authenticated
using(exists(select 1 from public.pens_profiles where user_id=auth.uid() and role='ADMIN'));

create function public.pens_send_feedback(p_message text) returns void
language plpgsql security definer set search_path='' as $$
begin
    insert into public.pens_feedback(sender_id,sender,message)
        select user_id,display_name,btrim(p_message) from public.pens_profiles where user_id=auth.uid() and role='STAFF';
    if not found then raise exception 'Akses petugas diperlukan' using errcode='42501'; end if;
end;
$$;
revoke all on function public.pens_equipment_photo(bigint),public.pens_review_report(bigint,text,text,text,text,boolean,text),
public.pens_send_feedback(text) from public,anon,authenticated;
grant execute on function public.pens_equipment_photo(bigint),public.pens_review_report(bigint,text,text,text,text,boolean,text),
public.pens_send_feedback(text) to authenticated;
notify pgrst,'reload schema';
commit;
