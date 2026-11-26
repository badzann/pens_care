begin;
alter table public.pens_profiles
    add column phone text not null default '' check (length(phone) <= 32),
    add column job text check (job in ('CLEANER','GARDENER')),
    add column avatar text check (length(avatar) <= 1048576);

-- The existing own-profile SELECT policy also protects these columns.
create function public.pens_save_profile(p_name text, p_phone text, p_job text, p_avatar text)
returns void language plpgsql security definer set search_path = '' as $$
begin
    if p_avatar is not null and (length(p_avatar) > 1048576
        or substring(decode(p_avatar, 'base64') from 1 for 3) <> decode('ffd8ff','hex')) then
        raise exception 'Foto tidak valid' using errcode = '22023';
    end if;
    update public.pens_profiles set display_name = btrim(p_name), phone = btrim(p_phone),
        job = p_job, avatar = p_avatar where user_id = auth.uid();
    if not found then raise exception 'Profil tidak ditemukan' using errcode = '42501'; end if;
end;
$$;
revoke all on function public.pens_save_profile(text,text,text,text) from public, anon, authenticated;
grant execute on function public.pens_save_profile(text,text,text,text) to authenticated;
notify pgrst, 'reload schema';
commit;
