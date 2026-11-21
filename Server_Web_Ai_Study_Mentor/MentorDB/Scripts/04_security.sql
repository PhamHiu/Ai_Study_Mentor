-- 04_security.sql — bảo mật Supabase: RLS cho bảng public (D7a) + quyền bucket Storage theo thư mục user (D7b).
-- Chạy tay trong Supabase SQL Editor SAU 01 ⇒ 02 ⇒ 03. Chạy lại nhiều lần không sao.
-- KHÔNG thêm / sửa / xóa bảng, cột: chỉ bật RLS + tạo bucket + policy Storage.
-- Nguồn: 11_Dong_Bo_Du_Lieu.md Mục 3.8 (D7a, D7b).

-- ── 1) D7a: bật RLS cho MỌI bảng schema public, KHÔNG tạo policy ──
-- ⇒ anon key / JWT trong APK không đọc / ghi được bảng nào qua PostgREST (/rest/v1).
-- Server kết nối bằng owner của bảng (không FORCE RLS) ⇒ không bị ảnh hưởng.
-- Supabase có event trigger ensure_rls tự bật cho bảng mới; vẫn chạy để chắc chắn (project khác / bảng tạo trước đó).
DO $$
DECLARE
    t text;
BEGIN
    FOR t IN SELECT c.relname FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
             WHERE n.nspname = 'public' AND c.relkind IN ('r', 'p')
    LOOP
        EXECUTE format('ALTER TABLE public.%I ENABLE ROW LEVEL SECURITY', t);
    END LOOP;
END $$;

-- ── 2) D7b: bucket attachments (riêng tư) + policy chỉ cho chủ thư mục ──
-- App upload ảnh / PDF vào <authUid>/<uid>.<đuôi> (upsert = true ⇒ cần cả INSERT + UPDATE).
-- Thư mục đầu tiên của đường dẫn phải = auth.uid() của người gọi.
-- DB không có Supabase Storage (vd PostgreSQL thường khi test) ⇒ bỏ qua phần này.
DO $$
BEGIN
    IF to_regclass('storage.objects') IS NULL THEN
        RAISE NOTICE '04_security: không có schema storage ⇒ bỏ qua quyền bucket';
        RETURN;
    END IF;

    INSERT INTO storage.buckets (id, name, public) VALUES ('attachments', 'attachments', false)
    ON CONFLICT (id) DO NOTHING;

    EXECUTE 'DROP POLICY IF EXISTS attachments_select_own ON storage.objects';
    EXECUTE $p$CREATE POLICY attachments_select_own ON storage.objects FOR SELECT TO authenticated
               USING (bucket_id = 'attachments' AND (storage.foldername(name))[1] = auth.uid()::text)$p$;

    EXECUTE 'DROP POLICY IF EXISTS attachments_insert_own ON storage.objects';
    EXECUTE $p$CREATE POLICY attachments_insert_own ON storage.objects FOR INSERT TO authenticated
               WITH CHECK (bucket_id = 'attachments' AND (storage.foldername(name))[1] = auth.uid()::text)$p$;

    EXECUTE 'DROP POLICY IF EXISTS attachments_update_own ON storage.objects';
    EXECUTE $p$CREATE POLICY attachments_update_own ON storage.objects FOR UPDATE TO authenticated
               USING (bucket_id = 'attachments' AND (storage.foldername(name))[1] = auth.uid()::text)
               WITH CHECK (bucket_id = 'attachments' AND (storage.foldername(name))[1] = auth.uid()::text)$p$;
END $$;
