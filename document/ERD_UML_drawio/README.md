# SƠ ĐỒ HỆ THỐNG (draw.io, UML 2.5) — AI STUDY MENTOR

Bản chuyển đổi từ bộ sơ đồ PlantUML trong `../ERD_UML/`. Kết quả kiểm tra chi tiết khi chuyển đổi ở `00_CHECKLIST.md`.

## Cách mở

- **draw.io Desktop** hoặc **https://app.diagrams.net** → *File › Open* → chọn file `.drawio`.
- **VS Code**: cài extension *Draw.io Integration* (hediet.vscode-drawio) rồi mở file trực tiếp.
- Xuất ảnh/PDF cho tài liệu: *File › Export as › PNG / SVG / PDF*.

## Danh mục

| File | Loại | Nội dung | Nguồn |
|---|---|---|---|
| `01_erd.drawio` | ERD (crow's foot, 2 trang khổ dọc 9:16) | Trang 1: Server PostgreSQL 18 bảng, 22 quan hệ · Trang 2: App Room 17 bảng, 10 quan hệ · cột + kiểu (`?` = NULL), PK/FK/U, nét liền = FK, nét đứt = tham chiếu logic (Room) · chữ đậm cỡ lớn để chèn báo cáo A4 · nhãn trên sơ đồ bằng tiếng Anh | `project_structure/10_Co_So_Du_Lieu.md` + EF snapshot + Room entity |
| `02_usecase.drawio` | Use case | 5 actor, 9 package, 32 use case, include/extend/trigger | `02_usecase.puml` |
| `class_diagram_2.drawio` | Class (UML 2.5, khổ dọc 9:16) | Domain model khớp code hiện tại: 19 lớp (16 nghiệp vụ + `AiModel`, `SyncLog` «server», `OutboxItem` «app») + 20 enumeration; thuộc tính theo Room / EF entity (đánh dấu ˢ chỉ server, ᴬ chỉ app), thao tác = UseCase / SyncHandler có thật; composition / association + bội số; nhãn tiếng Anh | Room entity + EF entity + `usecase/` + `AppConstants` |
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
- **Class / ERD:** màu header theo module. ERD: khối màu A tài khoản & hệ thống · B hội thoại AI · C game & luyện tập · D XP & phần thưởng · E thông báo & phản hồi · F giám sát AI · G hàng đợi đồng bộ (Room); hai trang Server/Room giữ cùng vị trí khối B, C để dễ đối chiếu.

## Cập nhật sơ đồ về sau

Sửa trực tiếp file `.drawio` bằng draw.io (Desktop / app.diagrams.net / VS Code), giữ đúng quy ước màu ở trên.
