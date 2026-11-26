begin;

alter table public.pens_equipment add column verified boolean not null default false;
alter table public.pens_status_events
    add column final_condition text,
    add column final_available boolean,
    add constraint pens_final_review_valid check (
        (final_condition is null and final_available is null)
        or (status = 'COMPLETED' and final_condition is not null
            and final_condition in ('GOOD', 'INSPECTION', 'DAMAGED', 'REPAIR')
            and final_available is not null)
    );

-- Legacy values have no audit marker. Preserve manual/non-default results and
-- equipment with a completed report; never invent historical final-review values.
update public.pens_equipment e set verified = true
where condition <> 'INSPECTION' or available
   or exists (select 1 from public.pens_reports r where r.equipment_id = e.id and r.status = 'COMPLETED');

-- Remove the old overload so old clients cannot complete without final review.
drop function public.pens_advance_report(bigint, text, text, text);
drop function public.pens_update_equipment(bigint, text, boolean, text, boolean);

create function public.pens_advance_report(p_id bigint, p_expected text, p_next text, p_note text,
    p_final_condition text default null, p_final_available boolean default null)
returns void
language plpgsql security definer set search_path = ''
as $$
declare
    v_actor text;
    v_status text;
    v_equipment bigint;
    v_note text := btrim(coalesce(p_note, ''));
begin
    select display_name into v_actor from public.pens_profiles
        where user_id = auth.uid() and role = 'ADMIN';
    if not found then
        raise exception 'Akses admin diperlukan.' using errcode = '42501';
    end if;

    select status, equipment_id into v_status, v_equipment from public.pens_reports where id = p_id for update;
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

    if p_next = 'COMPLETED' then
        if p_final_condition is null or p_final_condition not in ('GOOD', 'INSPECTION', 'DAMAGED', 'REPAIR')
           or p_final_available is null then
            raise exception 'Pilih kondisi akhir dan ketersediaan.' using errcode = '22023';
        end if;
        -- Serialize final reviews for the same equipment; last committed review wins.
        perform 1 from public.pens_equipment where id = v_equipment for update;
    elsif p_final_condition is not null or p_final_available is not null then
        raise exception 'Hasil akhir hanya untuk status Selesai.' using errcode = '22023';
    end if;

    update public.pens_reports set status = p_next where id = p_id;
    insert into public.pens_status_events (report_id, status, actor, note, final_condition, final_available)
        values (p_id, p_next, v_actor, v_note, p_final_condition, p_final_available);
    if p_next = 'COMPLETED' then
        update public.pens_equipment
            set condition = p_final_condition, available = p_final_available, verified = true
            where id = v_equipment;
    end if;
end;
$$;


revoke all on function public.pens_advance_report(bigint, text, text, text, text, boolean)
    from public, anon, authenticated;
grant execute on function public.pens_advance_report(bigint, text, text, text, text, boolean)
    to authenticated;

notify pgrst, 'reload schema';
commit;
