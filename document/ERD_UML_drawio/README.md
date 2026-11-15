# SƠ ĐỒ HỆ THỐNG (draw.io, UML 2.5) — AI STUDY MENTOR

Bản chuyển đổi từ bộ sơ đồ PlantUML trong `../ERD_UML/`. Kết quả kiểm tra chi tiết khi chuyển đổi ở `00_CHECKLIST.md`.

## Cách mở

- **draw.io Desktop** hoặc **https://app.diagrams.net** → *File › Open* → chọn file `.drawio`.
- **VS Code**: cài extension *Draw.io Integration* (hediet.vscode-drawio) rồi mở file trực tiếp.
- Xuất ảnh/PDF cho tài liệu: *File › Export as › PNG / SVG / PDF*.

## Danh mục

| File | Loại | Nội dung | Nguồn |
|---|---|---|---|
| `01_erd.drawio` | ERD (crow's foot) | 16 bảng PostgreSQL, PK/FK/U, 19 quan hệ, 6 ghi chú nghiệp vụ | `01_erd.puml` |
| `02_usecase.drawio` | Use case | 5 actor, 9 package, 32 use case, include/extend/trigger | `02_usecase.puml` |
| `class_diagram_2.drawio` | Class | 16 lớp domain, composition / association + multiplicity | `class_diagram_2.puml` |
| `04_seq_ask_question.drawio` | Sequence | Hỏi AI (text/ảnh), kiểm tra câu hỏi trùng, fallback Gemini → OpenAI, XP | `04_seq_ask_question.puml` |
| `05_seq_quiz.drawio` | Sequence | Tạo Game/EXAM/Practice, tải trọn gói, chấm trên máy, `/sync`, XP | `05_seq_quiz.puml` |
| `06_seq_game_xp_reward.drawio` | Sequence | XP đa nguồn, mở khóa và nhận phần thưởng theo level | `06_seq_game_xp_reward.puml` |
| `07_seq_fcm_notification.drawio` | Sequence | Thông báo Admin/Scheduler, gửi FCM, đánh dấu đã đọc | `07_seq_fcm_notification.puml` |
| `08_seq_offline_sync.drawio` | Sequence | Offline, Outbox, WorkManager, đồng bộ câu hỏi chờ | `08_seq_offline_sync.puml` |
| `10_act_ask_question.drawio` | Activity | Luồng hỏi bài | `10_act_ask_question.puml` |
| `11_act_game_play.drawio` | Activity | Luồng chơi Game, chấm trên máy, XP, phần thưởng | `11_act_game_play.puml` |
| `12_act_offline_sync.drawio` | Activity | Đọc offline, làm bài, đồng bộ | `12_act_offline_sync.puml` |

Mỗi sơ đồ có **chú giải (Legend)** giải thích màu vùng và ký hiệu.

## Quy ước màu

- **Sequence:** màu header lifeline theo tầng (actor, App, lưu trữ trên máy, backend, AI Gateway, database, dịch vụ ngoài, Admin web); màu khung fragment theo loại (`alt` vàng, `opt` xanh lá, `loop` xanh ngọc, `ref` tím); vạch xanh đậm = phân đoạn luồng.
- **Activity:** màu action theo nơi xử lý (trên máy, backend/DB, AI, lỗi); partition có nền riêng.
- **Use case:** mỗi package một màu.
- **Class / ERD:** màu header theo module (tài khoản, hội thoại AI, game & luyện tập, XP & phần thưởng, thông báo & bảng hỗ trợ). Hai sơ đồ dùng chung bố cục lưới để dễ đối chiếu.

## Cập nhật sơ đồ về sau

Sửa trực tiếp file `.drawio` bằng draw.io (Desktop / app.diagrams.net / VS Code), giữ đúng quy ước màu ở trên.
