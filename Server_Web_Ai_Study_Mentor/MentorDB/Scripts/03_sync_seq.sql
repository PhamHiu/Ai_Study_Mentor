-- 03_sync_seq.sql — trigger đồng bộ: gán sync_seq mỗi lần ghi + tự tăng config.version khi cấu hình đổi.
-- Chạy tay trong Supabase SQL Editor theo thứ tự: migration ⇒ 01 ⇒ 02 ⇒ 03.
-- Chạy lại nhiều lần không sao (CREATE OR REPLACE, DROP TRIGGER IF EXISTS).
-- Nguồn: 11_Dong_Bo_Du_Lieu.md Mục 2.4 · 05_Cau_Truc_Backend_WebAdmin.md Mục 5.6, 5.7.

-- ── 1) sync_seq: số thứ tự toàn cục, trigger gán mỗi INSERT / UPDATE (code C# không tự gán) ──
-- Pull đọc theo con trỏ "sync_seq > after". Mọi lệnh ghi của 1 user chạy trong ExecuteForUserAsync
-- (khóa theo user) ⇒ seq tăng đúng thứ tự commit, pull không sót.
CREATE SEQUENCE IF NOT EXISTS sync_seq;

CREATE OR REPLACE FUNCTION set_sync_seq() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    NEW.sync_seq := nextval('sync_seq');
    RETURN NEW;
END $$;

-- users + 9 bảng đồng bộ (10_Co_So_Du_Lieu.md Mục 2, "+5"). Bảng con đi kèm cha
-- (conversation_summary, quizzes, questions, quiz_answers) và bảng cấu hình / nhật ký KHÔNG có trigger này.
DO $$
DECLARE
    t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['users', 'conversations', 'messages', 'games', 'quiz_attempts', 'xp_ledger',
                             'user_level_rewards', 'notifications', 'ai_usage_logs', 'feedback']
    LOOP
        EXECUTE format('DROP TRIGGER IF EXISTS %I ON public.%I', 'trg_' || t || '_sync_seq', t);
        EXECUTE format('CREATE TRIGGER %I BEFORE INSERT OR UPDATE ON public.%I '
                       'FOR EACH ROW EXECUTE FUNCTION set_sync_seq()', 'trg_' || t || '_sync_seq', t);
    END LOOP;
END $$;

-- ── 2) config.version: tự tăng khi app_settings / level_rewards / ai_models đổi ──
-- Sửa từ Web Admin, Supabase Dashboard hay script đều tăng; SettingService KHÔNG tự cộng.
CREATE SEQUENCE IF NOT EXISTS config_version_seq;

-- Bắt đầu sau giá trị đang có (02 seed = 1 ⇒ lần đổi đầu tiên cho 2). Chạy lại script không làm lùi version.
SELECT setval('config_version_seq',
              GREATEST(COALESCE((SELECT (setting_value #>> '{}')::bigint
                                 FROM app_settings WHERE setting_key = 'config.version'), 1), 1));

CREATE OR REPLACE FUNCTION bump_config_version() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    UPDATE app_settings SET setting_value = to_jsonb(nextval('config_version_seq')), updated_at = now()
    WHERE setting_key = 'config.version';
    RETURN NULL;
END $$;

-- Theo câu lệnh (1 lệnh sửa nhiều dòng ⇒ +1). pg_trigger_depth() = 0: lệnh UPDATE bên trong hàm
-- không gọi lại trigger ⇒ không lặp vô hạn.
DROP TRIGGER IF EXISTS trg_settings_version ON public.app_settings;
CREATE TRIGGER trg_settings_version AFTER INSERT OR UPDATE OR DELETE ON public.app_settings
    FOR EACH STATEMENT WHEN (pg_trigger_depth() = 0) EXECUTE FUNCTION bump_config_version();

DROP TRIGGER IF EXISTS trg_rewards_version ON public.level_rewards;
CREATE TRIGGER trg_rewards_version AFTER INSERT OR UPDATE OR DELETE ON public.level_rewards
    FOR EACH STATEMENT WHEN (pg_trigger_depth() = 0) EXECUTE FUNCTION bump_config_version();

DROP TRIGGER IF EXISTS trg_ai_models_version ON public.ai_models;
CREATE TRIGGER trg_ai_models_version AFTER INSERT OR UPDATE OR DELETE ON public.ai_models
    FOR EACH STATEMENT WHEN (pg_trigger_depth() = 0) EXECUTE FUNCTION bump_config_version();
