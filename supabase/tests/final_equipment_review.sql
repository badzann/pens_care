-- Run after both migrations, on a test database with STAFF and ADMIN profiles.
-- All fixture records are rolled back. Identity sequences may advance.
begin;
do $$
declare
    v_staff uuid;
    v_admin uuid;
    v_report bigint;
    v_rejected bigint;
    v_equipment bigint;
    v_before jsonb;
    v_reports_before jsonb;
    v_other_equipment jsonb;
    v_after jsonb;
    v_key uuid := gen_random_uuid();
begin
    select user_id into strict v_staff from public.pens_profiles where role = 'STAFF' limit 1;
    select user_id into strict v_admin from public.pens_profiles where role = 'ADMIN' limit 1;
    select coalesce(jsonb_agg(to_jsonb(e) order by id), '[]') into v_other_equipment from public.pens_equipment e;
    select coalesce(jsonb_agg(to_jsonb(r) order by id), '[]') into v_reports_before from public.pens_reports r;

    perform set_config('request.jwt.claim.sub', v_staff::text, true);
    v_report := public.pens_submit_report(v_key, 'Test ' || v_key, 'OTHER', 'Test', 'Test', 'Test', null);
    select equipment_id into v_equipment from public.pens_reports where id = v_report;
    if (select verified from public.pens_equipment where id = v_equipment) then
        raise exception 'New equipment must be unverified';
    end if;

    -- New equipment with a rejected report remains unverified.
    perform set_config('request.jwt.claim.sub', v_admin::text, true);
    perform public.pens_advance_report(v_report, 'SUBMITTED', 'REVIEW', '');
    perform public.pens_advance_report(v_report, 'REVIEW', 'REJECTED', 'Test rejection');
    if (select verified from public.pens_equipment where id = v_equipment) then
        raise exception 'Rejection must not verify equipment';
    end if;

    perform set_config('request.jwt.claim.sub', v_staff::text, true);
    v_report := public.pens_submit_report(gen_random_uuid(), 'Test ' || v_key, 'OTHER', 'Test', 'Test', 'Test', null);
    perform set_config('request.jwt.claim.sub', v_admin::text, true);
    perform public.pens_advance_report(v_report, 'SUBMITTED', 'REVIEW', '');
    perform public.pens_advance_report(v_report, 'REVIEW', 'APPROVED', '');
    perform public.pens_advance_report(v_report, 'APPROVED', 'REPAIR', '');
    begin
        perform public.pens_advance_report(v_report, 'REPAIR', 'COMPLETED', '');
        raise exception 'Missing final review was accepted';
    exception when invalid_parameter_value then null;
    end;
    if (select status from public.pens_reports where id = v_report) <> 'REPAIR'
        or exists (select 1 from public.pens_status_events where report_id = v_report and status = 'COMPLETED') then
        raise exception 'Invalid completion changed report/history';
    end if;
    perform public.pens_advance_report(v_report, 'REPAIR', 'COMPLETED', '', 'GOOD', true);
    if not exists (select 1 from public.pens_equipment where id = v_equipment and verified and condition = 'GOOD' and available)
        or not exists (select 1 from public.pens_status_events where report_id = v_report and status = 'COMPLETED'
            and final_condition = 'GOOD' and final_available)
        or (select status from public.pens_reports where id = v_report) <> 'COMPLETED' then
        raise exception 'Completion did not save all results';
    end if;

    select to_jsonb(e) into v_before from public.pens_equipment e where id = v_equipment;
    perform set_config('request.jwt.claim.sub', v_staff::text, true);
    v_rejected := public.pens_submit_report(gen_random_uuid(), 'Test ' || v_key, 'OTHER', 'Test', 'Test', 'Test', null);
    perform set_config('request.jwt.claim.sub', v_admin::text, true);
    perform public.pens_advance_report(v_rejected, 'SUBMITTED', 'REVIEW', '');
    perform public.pens_advance_report(v_rejected, 'REVIEW', 'REJECTED', 'Test rejection');
    select to_jsonb(e) into v_after from public.pens_equipment e where id = v_equipment;
    if v_before is distinct from v_after then raise exception 'Rejection changed verified equipment'; end if;

    -- Later review of the same equipment stores the explicit false choice too.
    perform set_config('request.jwt.claim.sub', v_staff::text, true);
    v_report := public.pens_submit_report(gen_random_uuid(), 'Test ' || v_key, 'OTHER', 'Test', 'Test', 'Test', null);
    perform set_config('request.jwt.claim.sub', v_admin::text, true);
    perform public.pens_advance_report(v_report, 'SUBMITTED', 'REVIEW', '');
    perform public.pens_advance_report(v_report, 'REVIEW', 'APPROVED', '');
    perform public.pens_advance_report(v_report, 'APPROVED', 'REPLACEMENT', '');
    perform public.pens_advance_report(v_report, 'REPLACEMENT', 'COMPLETED', '', 'DAMAGED', false);
    if not exists (select 1 from public.pens_equipment where id = v_equipment and verified and condition = 'DAMAGED' and not available) then
        raise exception 'Unavailable choice was not stored';
    end if;

    select coalesce(jsonb_agg(to_jsonb(e) order by id), '[]') into v_after from public.pens_equipment e where id <> v_equipment;
    if v_other_equipment is distinct from v_after then raise exception 'Other equipment changed'; end if;
    select coalesce(jsonb_agg(to_jsonb(r) order by id), '[]') into v_after from public.pens_reports r where equipment_id <> v_equipment;
    if v_reports_before is distinct from v_after then raise exception 'Other reports changed'; end if;
    raise notice 'PASS: active, rejected, completed, validation and isolation';
end;
$$;
rollback;
