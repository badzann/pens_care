begin;

create or replace function public.pens_create_profile_for_auth_user()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
    insert into public.pens_profiles (user_id, role, display_name)
    values (new.id, 'STAFF', 'Petugas PENS')
    on conflict (user_id) do nothing;
    return new;
end;
$$;

revoke all on function public.pens_create_profile_for_auth_user()
    from public, anon, authenticated;

drop trigger if exists pens_create_profile_after_auth_insert on auth.users;
create trigger pens_create_profile_after_auth_insert
    after insert on auth.users
    for each row execute function public.pens_create_profile_for_auth_user();

-- Keep existing profiles, including roles assigned by the project administrator.
insert into public.pens_profiles (user_id, role, display_name)
select u.id, 'STAFF', 'Petugas PENS'
from auth.users as u
where not exists (
    select 1 from public.pens_profiles as p where p.user_id = u.id
)
on conflict (user_id) do nothing;

-- Profile edits go through pens_save_profile, which only updates the caller's
-- profile fields. Revoke any direct writes to role and user_id.
revoke insert, update, delete on public.pens_profiles from public, anon, authenticated;
revoke insert (user_id, role), update (user_id, role)
    on public.pens_profiles from public, anon, authenticated;

commit;
