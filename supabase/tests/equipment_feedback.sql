-- Run on a test project with one existing STAFF and ADMIN profile.
-- The fixtures are rolled back. Identity sequences may advance.
begin;
do $$
declare
    staff uuid;
    admin_id uuid;
    account_id uuid;
    profile_row public.pens_profiles%rowtype;
    report_id bigint;
    item_id bigint;
    fixture uuid := gen_random_uuid();
    initial_photo text := '/9j/AQ==';
    review_photo text := '/9j/Ag==';
begin
    select user_id into strict staff from public.pens_profiles where role='STAFF' limit 1;
    select user_id into strict admin_id from public.pens_profiles where role='ADMIN' limit 1;
    foreach account_id in array array[staff,admin_id] loop
        perform set_config('request.jwt.claim.sub',account_id::text,true);
        select * into strict profile_row from public.pens_profiles where user_id=account_id;
        perform public.pens_save_profile('Test '||fixture,profile_row.phone,profile_row.job,profile_row.avatar);
        if not exists(select 1 from public.pens_profiles where user_id=account_id and role=profile_row.role
                and display_name='Test '||fixture) then raise exception 'Profile readback failed'; end if;
    end loop;
    perform set_config('request.jwt.claim.sub',staff::text,true);
    perform public.pens_send_feedback(fixture::text);
    report_id := public.pens_submit_report(fixture,'Test '||fixture,'OTHER','Test','Test','Test',initial_photo);
    select equipment_id into strict item_id from public.pens_reports where id=report_id;
    if public.pens_equipment_photo(item_id) is distinct from initial_photo then raise exception 'Initial photo missing'; end if;
    perform set_config('request.jwt.claim.sub',admin_id::text,true);
    perform public.pens_review_report(report_id,'SUBMITTED','REVIEW','',null,null,review_photo);
    perform public.pens_review_report(report_id,'REVIEW','APPROVED','',null,null,null);
    if public.pens_equipment_photo(item_id) is distinct from review_photo
        or public.pens_read_photo(report_id) is distinct from initial_photo then raise exception 'Photo mismatch'; end if;
    if not exists(select 1 from public.pens_feedback where sender_id=staff and message=fixture::text and at is not null)
        then raise exception 'Feedback missing'; end if;
    begin
        perform public.pens_send_feedback('Admin submission');
        raise exception 'Admin submission was accepted';
    exception when insufficient_privilege then null;
    end;
end;
$$;
rollback;
