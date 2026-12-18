-- Menutup peringatan advisor keamanan Supabase:
--  * fungsi tanpa search_path tetap,
--  * fungsi SECURITY DEFINER yang bisa dipanggil tanpa login,
--  * ekstensi cube/earthdistance di schema public.

alter function public.is_valid_queue_transition(public.queue_status, public.queue_status)
    set search_path = public;
alter function public.enforce_queue_transition() set search_path = public;
alter function public.restaurant_accepting_queue(public.restaurants) set search_path = public;
alter function public.stamp_cancelled_by() set search_path = public;

-- Dipakai policy RLS untuk pengguna login saja; anon tidak punya hak apa pun di tabel itu.
revoke execute on function public.is_restaurant_staff(uuid) from public, anon;
grant execute on function public.is_restaurant_staff(uuid) to authenticated;

-- Fungsi trigger: tidak perlu dipanggil siapa pun lewat RPC.
revoke execute on function public.refresh_restaurant_rating() from public, anon, authenticated;

-- Ekstensi keluar dari public. Tidak ada fungsi aplikasi yang memanggilnya;
-- indeks restaurants_position_idx merujuk fungsinya lewat OID, jadi tetap jalan.
create schema if not exists extensions;
do $$ begin
    if (select n.nspname from pg_extension e join pg_namespace n on n.oid = e.extnamespace
        where e.extname = 'cube') = 'public' then
        alter extension cube set schema extensions;
    end if;
    if (select n.nspname from pg_extension e join pg_namespace n on n.oid = e.extnamespace
        where e.extname = 'earthdistance') = 'public' then
        alter extension earthdistance set schema extensions;
    end if;
end $$;
