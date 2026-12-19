-- =============================================================================
-- NGANTRIIN: daftar restoran untuk anon tanpa is_restaurant_staff
-- =============================================================================
-- 0027 mencabut EXECUTE is_restaurant_staff dari anon, tapi policy
-- restaurants_select_listed (0019) masih memanggilnya untuk anon juga.
-- Postgres memeriksa hak fungsi saat query direncanakan, jadi setiap SELECT
-- anon ke restaurants gagal dengan "permission denied for function", bukan
-- sekadar tanpa baris. Anon cukup melihat restoran yang tayang; cabang lain
-- (pembuat, staf, punya tiket) hanya bermakna untuk pengguna login.
-- =============================================================================

drop policy if exists restaurants_select_listed on public.restaurants;
create policy restaurants_select_listed on public.restaurants
    for select to authenticated using (
        is_active
        or created_by = auth.uid()
        or public.is_restaurant_staff(id)
        or exists (
            select 1 from public.queues q
            where q.restaurant_id = restaurants.id and q.user_id = auth.uid()
        )
    );

drop policy if exists restaurants_select_listed_anon on public.restaurants;
create policy restaurants_select_listed_anon on public.restaurants
    for select to anon using (is_active);
