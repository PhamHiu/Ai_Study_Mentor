-- 02_seed_data.sql — dữ liệu mặc định: app_settings, ai_models, level_rewards.
-- Chạy tay trong Supabase SQL Editor theo thứ tự: migration ⇒ 01 ⇒ 02 ⇒ 03 (03 đọc config.version để đặt sequence).
-- Chạy lại nhiều lần không sao: chỉ THÊM khóa / dòng còn thiếu, KHÔNG ghi đè giá trị Admin đã sửa.
-- KHÔNG ghi khóa API thật vào file này: Admin nhập api_key ở trang Setting (Web Admin).
-- Nguồn: 05_Cau_Truc_Backend_WebAdmin.md Mục 5.7 · 06_Cau_Truc_Android_MVVM.md Mục 6.1 · 10_Co_So_Du_Lieu.md Mục 2.

-- 1) app_settings — setting_value là jsonb (app đọc bằng JSON: số, chuỗi, mảng)
--    ai.<vị trí>_base_url / _api_key KHÔNG lưu ở đây: server ghép từ ai_models khi trả GET /config.
--    prompt.* không seed: app dùng prompt mặc định trong AiPrompts.
INSERT INTO app_settings (setting_key, setting_value, description) VALUES
    ('config.version',                 '1',                    'Phiên bản cấu hình — trigger 03 tự tăng, không sửa tay'),
    ('quota.chat_per_day',             '30',                   'Số câu hỏi AI tối đa mỗi ngày'),
    ('quota.game_per_day',             '10',                   'Số game tạo tối đa mỗi ngày'),
    ('game.max_questions',             '20',                   'Số câu tối đa của 1 game EXAM'),
    ('game.exam_minutes_per_question', '1',                    'Số phút cho mỗi câu của bài EXAM'),
    ('xp.level_thresholds',            '[100, 250, 500, 1000]', 'Mốc XP lên Lv2–Lv5; sau Lv5 mỗi mốc ×2'),
    ('xp.stage_reward',                '[20, 40, 60, 50]',     'XP hoàn thành màn: STANDARD màn 1 / 2 / 3 · EXAM'),
    ('abuse.blocked_keywords',         '[]',                   'Từ khóa bị chặn khi hỏi AI (F45)'),
    ('ai.primary_provider',            '"deepseek"',           'Vị trí AI chính — nhà cung cấp (khớp ai_models.provider)'),
    ('ai.primary_model',               '"deepseek-v4.1-flash"', 'Vị trí AI chính — model (khớp ai_models.model)'),
    ('ai.fallback_provider',           '"vilao"',              'Vị trí AI dự phòng — nhà cung cấp'),
    ('ai.fallback_model',              '"vgpt/gpt-6.1-sol"',   'Vị trí AI dự phòng — model'),
    ('ai.image_provider',              '"vilao"',              'Vị trí tạo ảnh — nhà cung cấp'),
    ('ai.image_model',                 '"bh5/gemini-3.1-flash-lite-image"', 'Vị trí tạo ảnh — model')
ON CONFLICT (setting_key) DO NOTHING;

-- 2) ai_models — mỗi cặp (provider, model) của 3 vị trí trên; api_key rỗng, giá 0 (Admin nhập sau)
INSERT INTO ai_models (provider, model, base_url, api_key, input_price_per_1m, output_price_per_1m) VALUES
    ('deepseek', 'deepseek-v4.1-flash',             'https://api.vilao.ai/v1', '', 0, 0),
    ('vilao',    'vgpt/gpt-6.1-sol',                'https://api.vilao.ai/v1', '', 0, 0),
    ('vilao',    'bh5/gemini-3.1-flash-lite-image', 'https://api.vilao.ai/v1', '', 0, 0)
ON CONFLICT (provider, model) DO NOTHING;

-- 3) level_rewards — chép từ app data/local/seed/DefaultRewardCatalog.kt (giữ reward_id để khớp dữ liệu app)
INSERT INTO level_rewards (reward_id, level_required, reward_name, description, reward_type, reward_value) VALUES
    (1, 2, 'Avatar Cú mèo',       'Ảnh đại diện cú mèo chăm học',       'avatar', 'avatar_owl'),
    (2, 3, 'Theme Đại dương',     'Giao diện màu xanh biển',            'theme',  'theme_ocean'),
    (3, 4, 'Huy hiệu Chăm chỉ',   'Đạt cấp 4 trong hành trình học tập', 'badge',  'badge_diligent'),
    (4, 5, 'Avatar Phi hành gia', NULL,                                 'avatar', 'avatar_astronaut'),
    (5, 6, 'Theme Thiên hà',      NULL,                                 'theme',  'theme_galaxy')
ON CONFLICT (reward_id) DO NOTHING;

-- Đã ghi reward_id tường minh ⇒ dời sequence để Admin thêm reward mới không trùng khóa
SELECT setval(pg_get_serial_sequence('level_rewards', 'reward_id'),
              GREATEST((SELECT MAX(reward_id) FROM level_rewards), 1));
