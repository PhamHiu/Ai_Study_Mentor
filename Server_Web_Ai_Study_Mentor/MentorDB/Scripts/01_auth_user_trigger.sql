-- 01_auth_user_trigger.sql — chạy tay trong Supabase SQL Editor, SAU KHI đã tạo bảng public.users (migration).
-- Mỗi tài khoản Supabase Auth mới (email, Google, Facebook) ⇒ 1 dòng public.users (role = student, status = active).
-- Xóa tài khoản trong Supabase Auth ⇒ dòng users bị xóa theo (FK ON DELETE CASCADE).
-- Chạy lại nhiều lần không sao.

-- 1) Khóa ngoại users.auth_user_id → auth.users(id)
ALTER TABLE public.users DROP CONSTRAINT IF EXISTS fk_users_auth_users;
ALTER TABLE public.users
    ADD CONSTRAINT fk_users_auth_users
    FOREIGN KEY (auth_user_id) REFERENCES auth.users (id) ON DELETE CASCADE;

-- 2) Hàm tạo dòng users. display_name: đăng ký email gửi "display_name"; Google/Facebook có sẵn "full_name"/"name".
CREATE OR REPLACE FUNCTION public.handle_new_auth_user()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
    -- Ghi rõ mọi cột NOT NULL (vài cột không có DEFAULT trong DB)
    INSERT INTO public.users (auth_user_id, email, display_name, role, status,
                              is_minor, total_xp, level, current_streak, longest_streak, row_version, sync_seq)
    VALUES (
        NEW.id,
        NEW.email,
        LEFT(COALESCE(
            NEW.raw_user_meta_data ->> 'display_name',
            NEW.raw_user_meta_data ->> 'full_name',
            NEW.raw_user_meta_data ->> 'name'), 100),
        'student',
        'active',
        false, 0, 1, 0, 0, 1, 0)
    ON CONFLICT (auth_user_id) DO NOTHING;
    RETURN NEW;
END;
$$;

-- 3) Trigger
DROP TRIGGER IF EXISTS on_auth_user_created ON auth.users;
CREATE TRIGGER on_auth_user_created
    AFTER INSERT ON auth.users
    FOR EACH ROW EXECUTE FUNCTION public.handle_new_auth_user();

-- Tạo Admin (05 Mục 8): tạo user trong Supabase Dashboard rồi chạy
--   UPDATE public.users SET role = 'admin' WHERE email = '<email admin>';
