begin;

create table public.pens_profiles (
    user_id uuid primary key references auth.users(id) on delete cascade,
    role text not null check (role in ('STAFF', 'ADMIN')),
    display_name text not null check (char_length(btrim(display_name)) between 1 and 80)
);

create table public.pens_equipment (
    id bigint generated always as identity primary key,
    name text not null check (char_length(btrim(name)) between 1 and 80),
    equipment_type text not null check (equipment_type in (
        'CUTTING', 'WATERING', 'SWEEPING', 'WASTE', 'POWERED_CLEANING', 'ACCESS', 'PROTECTION', 'OTHER'
    )),
    category text not null check (char_length(btrim(category)) between 1 and 80),
    location text not null check (char_length(btrim(location)) between 1 and 90),
    image_key text not null default '',
    condition text not null default 'INSPECTION' check (condition in ('GOOD', 'INSPECTION', 'DAMAGED', 'REPAIR')),
    available boolean not null default false
);

create unique index pens_equipment_identity
    on public.pens_equipment (equipment_type, lower(name), lower(location));

create table public.pens_reports (
    id bigint generated always as identity primary key,
    code text not null unique,
    draft_key uuid not null,
    equipment_id bigint not null references public.pens_equipment(id),
    equipment_name text not null check (char_length(btrim(equipment_name)) between 1 and 80),
    equipment_type text not null check (equipment_type in (
        'CUTTING', 'WATERING', 'SWEEPING', 'WASTE', 'POWERED_CLEANING', 'ACCESS', 'PROTECTION', 'OTHER'
    )),
    category text not null check (char_length(btrim(category)) between 1 and 80),
    location text not null check (char_length(btrim(location)) between 1 and 90),
    description text not null check (char_length(btrim(description)) between 1 and 500),
    author_id uuid references auth.users(id) on delete set null,
    author text not null,
    created_at timestamptz not null default now(),
    status text not null default 'SUBMITTED' check (status in (
        'SUBMITTED', 'REVIEW', 'APPROVED', 'REPAIR', 'REPLACEMENT', 'COMPLETED', 'REJECTED'
    )),
    has_photo boolean not null default false,
    unique (author_id, draft_key)
);

create index pens_reports_equipment_id on public.pens_reports (equipment_id);

create table public.pens_status_events (
    id bigint generated always as identity primary key,
    report_id bigint not null references public.pens_reports(id) on delete cascade,
    status text not null check (status in (
        'SUBMITTED', 'REVIEW', 'APPROVED', 'REPAIR', 'REPLACEMENT', 'COMPLETED', 'REJECTED'
    )),
    at timestamptz not null default now(),
    actor text not null,
    note text not null default '' check (char_length(note) <= 300),
    unique (report_id, status)
);

create table public.pens_report_photos (
    report_id bigint primary key references public.pens_reports(id) on delete cascade,
    jpeg bytea not null check (
        octet_length(jpeg) between 4 and 786432
        and substring(jpeg from 1 for 3) = decode('ffd8ff', 'hex')
    )
);

alter table public.pens_profiles enable row level security;
alter table public.pens_equipment enable row level security;
alter table public.pens_reports enable row level security;
alter table public.pens_status_events enable row level security;
alter table public.pens_report_photos enable row level security;

revoke all on public.pens_profiles, public.pens_equipment, public.pens_reports,
    public.pens_status_events, public.pens_report_photos from public, anon, authenticated;
grant select on public.pens_profiles, public.pens_equipment, public.pens_reports,
    public.pens_status_events, public.pens_report_photos to authenticated;

create policy pens_own_profile on public.pens_profiles for select to authenticated
    using (user_id = (select auth.uid()));

create policy pens_read_equipment on public.pens_equipment for select to authenticated
    using ((select exists (
        select 1 from public.pens_profiles where user_id = (select auth.uid())
    )));

create policy pens_read_reports on public.pens_reports for select to authenticated
    using (
        (select exists (
            select 1 from public.pens_profiles where user_id = (select auth.uid()) and role = 'ADMIN'
        ))
        or (
            author_id = (select auth.uid())
            and (select exists (
                select 1 from public.pens_profiles where user_id = (select auth.uid()) and role = 'STAFF'
            ))
        )
    );

create policy pens_read_history on public.pens_status_events for select to authenticated
    using (exists (select 1 from public.pens_reports where id = report_id));

create policy pens_read_photo on public.pens_report_photos for select to authenticated
    using (exists (select 1 from public.pens_reports where id = report_id));

-- One transaction stores the report, initial event and optional JPEG together.
create function public.pens_submit_report(
    p_draft_key uuid, p_name text, p_type text, p_category text, p_location text,
    p_description text, p_photo_base64 text default null
) returns bigint
language plpgsql security definer set search_path = ''
as $$
declare
    v_user uuid := auth.uid();
    v_actor text;
    v_equipment bigint;
    v_report bigint;
    v_photo bytea;
    v_year int := extract(year from now() at time zone 'Asia/Jakarta');
begin
    select display_name into v_actor from public.pens_profiles
        where user_id = v_user and role = 'STAFF';
    if not found then
        raise exception 'Akses petugas diperlukan.' using errcode = '42501';
    end if;

    -- Serialize retries for the same staff member and draft, even across devices.
    perform pg_advisory_xact_lock(hashtextextended(v_user::text || '/' || p_draft_key::text, 0));
    select id into v_report from public.pens_reports
        where author_id = v_user and draft_key = p_draft_key;
    if found then
        return v_report;
    end if;

    if char_length(p_photo_base64) > 1048576 then
        raise exception 'Ukuran foto terlalu besar.' using errcode = '22023';
    end if;
    v_photo := decode(p_photo_base64, 'base64');

    insert into public.pens_equipment (name, equipment_type, category, location)
    values (btrim(p_name), p_type, btrim(p_category), btrim(p_location))
    on conflict (equipment_type, lower(name), lower(location)) do nothing;

    select id into strict v_equipment from public.pens_equipment
        where equipment_type = p_type
            and lower(name) = lower(btrim(p_name))
            and lower(location) = lower(btrim(p_location));

    insert into public.pens_reports (
        code, draft_key, equipment_id, equipment_name, equipment_type, category,
        location, description, author_id, author, has_photo
    ) values (
        p_draft_key::text, p_draft_key, v_equipment, btrim(p_name), p_type, btrim(p_category),
        btrim(p_location), btrim(p_description), v_user, v_actor, v_photo is not null
    ) returning id into v_report;

    update public.pens_reports
        set code = 'PC-' || v_year || '-' || lpad(v_report::text, greatest(3, length(v_report::text)), '0')
        where id = v_report;
    insert into public.pens_status_events (report_id, status, actor)
        values (v_report, 'SUBMITTED', v_actor);
    if v_photo is not null then
        insert into public.pens_report_photos (report_id, jpeg) values (v_report, v_photo);
    end if;
    return v_report;
end;
$$;

create function public.pens_advance_report(p_id bigint, p_expected text, p_next text, p_note text)
returns void
language plpgsql security definer set search_path = ''
as $$
declare
    v_actor text;
    v_status text;
    v_note text := btrim(coalesce(p_note, ''));
begin
    select display_name into v_actor from public.pens_profiles
        where user_id = auth.uid() and role = 'ADMIN';
    if not found then
        raise exception 'Akses admin diperlukan.' using errcode = '42501';
    end if;

    select status into v_status from public.pens_reports where id = p_id for update;
    if not found or v_status is distinct from p_expected then
        raise sqlstate 'PT409' using message = 'Status laporan berubah. Periksa pembaruan terbaru.';
    end if;
    if not coalesce(case v_status
        when 'SUBMITTED' then p_next = 'REVIEW'
        when 'REVIEW' then p_next in ('APPROVED', 'REJECTED')
        when 'APPROVED' then p_next in ('REPAIR', 'REPLACEMENT')
        when 'REPAIR' then p_next in ('COMPLETED', 'REPLACEMENT')
        when 'REPLACEMENT' then p_next = 'COMPLETED'
        else false
    end, false) then
        raise exception 'Perubahan status tidak sah.' using errcode = '22023';
    end if;
    if char_length(v_note) > 300 or (p_next = 'REJECTED' and v_note = '') then
        raise exception 'Isi alasan penolakan dan batasi catatan hingga 300 karakter.' using errcode = '22023';
    end if;

    update public.pens_reports set status = p_next where id = p_id;
    insert into public.pens_status_events (report_id, status, actor, note)
        values (p_id, p_next, v_actor, v_note);
end;
$$;

create function public.pens_update_equipment(
    p_id bigint, p_expected_condition text, p_expected_available boolean, p_condition text, p_available boolean
) returns void
language plpgsql security definer set search_path = ''
as $$
begin
    if not exists (select 1 from public.pens_profiles where user_id = auth.uid() and role = 'ADMIN') then
        raise exception 'Akses admin diperlukan.' using errcode = '42501';
    end if;
    update public.pens_equipment set condition = p_condition, available = p_available
        where id = p_id and condition = p_expected_condition and available = p_expected_available;
    if not found then
        raise sqlstate 'PT409' using message = 'Data peralatan berubah. Periksa pembaruan terbaru.';
    end if;
end;
$$;

create function public.pens_read_photo(p_id bigint) returns text
language sql stable security invoker set search_path = ''
as $$
    select encode(jpeg, 'base64') from public.pens_report_photos where report_id = p_id
$$;

revoke all on function
    public.pens_submit_report(uuid, text, text, text, text, text, text),
    public.pens_advance_report(bigint, text, text, text),
    public.pens_update_equipment(bigint, text, boolean, text, boolean),
    public.pens_read_photo(bigint)
from public, anon, authenticated;
grant execute on function
    public.pens_submit_report(uuid, text, text, text, text, text, text),
    public.pens_advance_report(bigint, text, text, text),
    public.pens_update_equipment(bigint, text, boolean, text, boolean),
    public.pens_read_photo(bigint)
to authenticated;

commit;
