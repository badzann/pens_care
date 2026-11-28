-- Run section 1 first. If any check is false, apply the missing migrations.
-- Run sections 2–4 after all checks pass. These queries only read data.

-- 1. Verify the Supabase schema used by PENS CARE Cloud.
select
    to_regclass('public.pens_profiles') is not null as profiles_table_ready,
    to_regprocedure('public.pens_save_profile(text,text,text,text)') is not null
        as profile_save_ready,
    exists (
        select 1
        from pg_trigger as t
        where t.tgrelid = 'auth.users'::regclass
          and t.tgname = 'pens_create_profile_after_auth_insert'
          and t.tgenabled in ('O', 'A')
    ) as profile_trigger_ready,
    to_regprocedure('public.pens_advance_report(bigint,text,text,text,text,boolean)') is not null
        as final_review_ready,
    to_regprocedure('public.pens_review_report(bigint,text,text,text,text,boolean,text)') is not null
        as review_photo_ready,
    to_regclass('public.pens_feedback') is not null
        and to_regprocedure('public.pens_send_feedback(text)') is not null
        as feedback_ready;

-- 2. Profiles and permissions. After making a test user in Auth, the UUID
-- should appear with role STAFF. The missing-profile count should be zero.
select u.id as auth_uuid, p.user_id as profile_uuid, p.display_name, p.role
from auth.users as u
left join public.pens_profiles as p on p.user_id = u.id
order by u.created_at desc
limit 20;

select count(*) as accounts_without_profile
from auth.users as u
where not exists (
    select 1 from public.pens_profiles as p where p.user_id = u.id
);

select
    has_function_privilege('authenticated', 'public.pens_save_profile(text,text,text,text)', 'EXECUTE')
        as app_can_use_profile_save,
    has_column_privilege('authenticated', 'public.pens_profiles', 'role', 'UPDATE')
        as app_can_change_role;

-- 3. Recent reports, equipment condition and photo source.
-- To check one test report, uncomment the WHERE line and set its code.
select
    r.code, r.status, e.id as equipment_id, e.name as equipment_name,
    e.verified, e.condition, e.available,
    exists (
        select 1 from public.pens_report_photos as p where p.report_id = r.id
    ) as report_has_photo,
    case
        when exists (
            select 1 from public.pens_equipment_photos as p where p.equipment_id = e.id
        ) then 'Foto tinjauan Admin'
        when exists (
            select 1
            from public.pens_reports as related_report
            join public.pens_report_photos as p on p.report_id = related_report.id
            where related_report.equipment_id = e.id
        ) then 'Foto laporan'
        else 'Tanpa foto'
    end as equipment_photo_source
from public.pens_reports as r
join public.pens_equipment as e on e.id = r.equipment_id
-- where r.code = 'PC-2026-001'
order by r.id desc
limit 20;

-- 4. Recent feedback. Send a test message from the app as Petugas.
select sender, message, at at time zone 'Asia/Jakarta' as waktu_wib
from public.pens_feedback
order by at desc, id desc
limit 20;
