# CHECKLIST CHUYỂN ĐỔI SƠ ĐỒ PlantUML → draw.io (UML 2.5)

| | |
|---|---|
| **Nguồn (chỉ đọc)** | `../ERD_UML/*.puml` — KHÔNG chỉnh sửa |
| **Đích** | `ERD_UML_drawio/*.drawio` (mở bằng draw.io Desktop / app.diagrams.net / VS Code extension "Draw.io Integration") |
| **Công cụ** | `_generator/*.ps1` (PowerShell 5.1) — đọc `.puml`, dựng bố cục, xuất XML draw.io; `verify.ps1` đối chiếu lại |
| **Bằng chứng an toàn** | `_generator/original_hashes.txt` — SHA-256 của file gốc trước khi chuyển; so lại ở bước cuối |

## A. Quy ước ký hiệu UML 2.5 áp dụng

| Loại sơ đồ | Ký hiệu |
|---|---|
| Sequence | Lifeline (head + đường đứt), actor lifeline hình người; message đồng bộ: nét liền + đầu mũi tên đặc; reply: nét đứt + đầu mở; self-message; combined fragment `alt` / `opt` / `loop` (khung có nhãn ngũ giác, guard `[điều kiện]`, toán hạng tách bằng nét đứt); `ref` (interaction use); note (comment); số thứ tự message `n:` |
| Activity | Initial node (chấm đen), action (chữ nhật bo góc), decision/merge (hình thoi), guard `[ ]` trên cạnh, activity final (vòng tròn kép), activity partition (khung có tên) |
| Use case | Actor (hình người) ngoài system boundary, use case (elip), package (hình folder), association (nét liền), `«include»` / `«extend»` / `«trigger»` (nét đứt, mũi tên mở), comment |
| Class | Class 3 ngăn (tên / thuộc tính / thao tác), visibility `+ - # ~`, association có multiplicity và tên, composition (thoi đặc phía tổng thể), comment |
| ERD | Bảng (entity) với PK/FK/U, quan hệ crow's foot (IE notation) giữ đúng bản số của bản gốc — ERD không thuộc UML nên dùng ký hiệu ER chuẩn |

**Bố cục:** mỗi vùng/tầng có màu nền riêng (chú giải trong từng sơ đồ); đường nối vuông góc có điểm gấp tính sẵn để hạn chế giao nhau; nhãn có nền trắng.

## B. Danh sách task

| # | Task | File | Trạng thái | Kiểm tra |
|---|---|---|---|---|
| 0.1 | Tạo folder đích, lưu SHA-256 file gốc | `_generator/original_hashes.txt` | ☑ | — |
| 0.2 | Viết thư viện dựng XML draw.io + style UML | `_generator/lib.ps1` | ☑ | — |
| 0.3 | Viết bộ chuyển Sequence | `_generator/seq.ps1` | ☑ | — |
| 0.4 | Viết bộ chuyển Activity | `_generator/act.ps1` | ☑ | — |
| 0.5 | Viết bộ chuyển Use case / Class / ERD | `_generator/usecase.ps1`, `class.ps1`, `erd.ps1` | ☑ | — |
| 0.6 | Viết script đối chiếu + kiểm thử âm | `_generator/verify.ps1`, `verify_more.ps1` | ☑ | — |
| 1 | Chuyển `04_seq_ask_question` | `04_seq_ask_question.drawio` | ☑ | ☑ |
| 2 | Chuyển `05_seq_quiz` | `05_seq_quiz.drawio` | ☑ | ☑ |
| 3 | Chuyển `06_seq_game_xp_reward` | `06_seq_game_xp_reward.drawio` | ☑ | ☑ |
| 4 | Chuyển `07_seq_fcm_notification` | `07_seq_fcm_notification.drawio` | ☑ | ☑ |
| 5 | Chuyển `08_seq_offline_sync` | `08_seq_offline_sync.drawio` | ☑ | ☑ |
| 6 | Chuyển `10_act_ask_question` | `10_act_ask_question.drawio` | ☑ | ☑ |
| 7 | Chuyển `11_act_game_play` | `11_act_game_play.drawio` | ☑ | ☑ |
| 8 | Chuyển `12_act_offline_sync` | `12_act_offline_sync.drawio` | ☑ | ☑ |
| 9 | Chuyển `02_usecase` | `02_usecase.drawio` | ☑ | ☑ |
| 10 | Chuyển `class_diagram_2` | `class_diagram_2.drawio` | ☑ | ☑ |
| 11 | Chuyển `01_erd` | `01_erd.drawio` | ☑ | ☑ |
| 12 | So SHA-256 file gốc (không bị sửa) | `ERD_UML/` | ☑ | ☑ |
| 13 | Viết README cho folder mới | `README.md` | ☑ | — |

## C. Tiêu chí kiểm tra từng file

1. **Đủ phần tử:** số lifeline/actor/use case/class/bảng/action/decision bằng bản gốc.
2. **Đúng luồng:** mọi message/cạnh có đúng nguồn → đích, đúng nhãn, đúng thứ tự (sequence: theo trục dọc; activity: theo cạnh nối).
3. **Đúng cấu trúc:** fragment `alt/opt/loop/ref`, nhánh `if/else`, vòng `repeat/while`, partition, quan hệ, bản số giữ nguyên.
4. **Ký hiệu UML 2.5** đúng bảng A.
5. **Bố cục:** không có hai phần tử đè lên nhau; đường nối không đi xuyên qua phần tử.

## D. Kết quả kiểm tra

_(cập nhật sau mỗi file)_

### Nhóm Sequence (04–08) — `verify.ps1` đối chiếu từng message

Mỗi message được so theo **thứ tự trục dọc, số thứ tự, người gửi → người nhận, loại mũi tên (đồng bộ / reply), nội dung, và fragment + toán hạng (operand) bao quanh** — tức là kiểm tra message nằm đúng nhánh `alt/else`, `opt`, `loop` như bản gốc. Ngoài ra đếm lifeline, fragment, separator `else`, `ref`, note, vạch phân đoạn; kiểm tra note/ref/vạch phân đoạn không đè nhau và không có mũi tên chạy xuyên qua chúng.

Kiểm thử âm (độ tin cậy của bộ kiểm tra): sửa cố ý 1 nội dung message và 1 loại mũi tên trong bản sao của 04 ⇒ `verify.ps1` báo **FAIL** đúng 2 lỗi.

| File | Lifeline | Message | alt / opt / loop / ref | else | Note | Phân đoạn | Kết quả |
|---|---|---|---|---|---|---|---|
| 04_seq_ask_question | 8 | 51 | 5 / 4 / 0 / 1 | 5 | 5 | 2 | ✅ 21/21 |
| 05_seq_quiz | 6 | 71 | 5 / 1 / 2 / 1 | 6 | 3 | 6 | ✅ 19/19 |
| 06_seq_game_xp_reward | 4 | 25 | 4 / 1 / 1 / 0 | 8 | 2 | 3 | ✅ 17/17 |
| 07_seq_fcm_notification | 7 | 23 | 3 / 0 / 1 / 0 | 4 | 1 | 3 | ✅ 20/20 |
| 08_seq_offline_sync | 7 | 46 | 3 / 1 / 2 / 1 | 6 | 3 | 4 | ✅ 20/20 |

### Nhóm Activity (10–12) — `verify.ps1` + `verify_more.ps1`

Đối chiếu: đủ action (đúng từng chữ), đủ decision; **guard trên mọi nhánh ra của từng decision** khớp `then/else/elseif`, `repeat while … is`, `while … is / endwhile`; **mọi cặp action liền nhau** trong bản gốc có cạnh nối trực tiếp; **action đầu tiên của mỗi nhánh** nằm sau đúng guard; mọi nút đi tới được từ initial node, không có ngõ cụt, final node không có cạnh ra, merge ≥ 2 vào / 1 ra; action trong `partition` nằm trong khung partition; không nút nào đè nhau, không cạnh nào xuyên qua nút; đếm số chỗ cạnh cắt nhau.

Kiểm thử âm: đổi 1 guard `[yes]` → `[no]` và xóa 1 cạnh trong bản sao của 10 ⇒ báo **FAIL** 4 mục (guard sai, mất cạnh, nút không tới được, ngõ cụt).

| File | Action | Decision | Merge | Final | Partition | Cạnh cắt nhau | Kết quả |
|---|---|---|---|---|---|---|---|
| 10_act_ask_question | 33 | 10 | 6 | 5 | 0 | 0 | ✅ 18/18 |
| 11_act_game_play | 39 | 7 | 5 | 2 | 4 | 0 | ✅ 18/18 |
| 12_act_offline_sync | 20 | 8 | 5 | 2 | 0 | 0 | ✅ 18/18 |

> Ghi chú bản gốc 11: `repeat while (…) is (yes)` + `->end;` ⇒ cạnh quay lại mang guard `[yes]`, cạnh thoát mang `[end]` (giữ nguyên nhãn bản gốc). `elseif (duplicate) then` ở 12 được vẽ thành một decision có 3 nhánh `[answered]` / `[duplicate]` / `[AI error / network]` — tương đương về logic.

### Use Case (02) — `verify_more.ps1`

Đối chiếu: 5 actor, 32 use case, 9 package, 3 note; **49 quan hệ** — mỗi quan hệ đúng 2 đầu, đúng chiều, đúng loại (association / `«include»` / `«extend»` / `«trigger»` / neo note) và đúng nhãn; mọi use case nằm trong đúng package; actor nằm ngoài system boundary; không phần tử nào đè nhau; không đường nào xuyên qua use case/actor/note.

| File | Actor | Use case | Package | Quan hệ | Note | Cạnh cắt nhau | Kết quả |
|---|---|---|---|---|---|---|---|
| 02_usecase | 5 | 32 | 9 | 49 | 3 | 11 | ✅ 11/11 |

> Bố cục: package xếp dọc theo thứ tự giữ mũi tên `include/extend` ngắn; cột trái = use case actor dùng trực tiếp, cột phải = use case được include/extend; đường nối bám vào mép phần tử (không nhắm tâm) nên không cắt qua elip khác. 11 chỗ cắt nhau còn lại: 10 chỗ là đường tới actor phụ (AI System, FCM) cắt 2 làn dọc `ANSWER «include» XP` và `SENDFB «trigger» FEEDBACK` (bắt buộc vì actor phụ phải ở ngoài, bên phải hệ thống), 1 chỗ trong package Game. Association vẽ nét liền không mũi tên theo UML 2.5 (bản gốc PlantUML dùng `-->` chỉ để vẽ). Thứ tự hàng trong package Admin được đổi (`Handle user feedback` lên đầu) để đường `«trigger»` không cắt đường tới FCM — không đổi nội dung.

### Class diagram — `verify_more.ps1`

Đối chiếu từng lớp: **đủ thuộc tính và thao tác, đúng thứ tự** (visibility, tên, kiểu, stereotype `«PK»/«FK»/«Unique»`, ghi chú); 19 quan hệ — đúng 2 đầu, đúng loại (composition ◆ ở phía tổng thể / association), **đúng multiplicity cả 2 đầu** và tên quan hệ; 4 note đúng nội dung, neo đúng lớp; không hộp nào đè nhau, không đường nào xuyên qua hộp; chữ không bị tràn khỏi hộp (hộp đầy nhất 94%).

| File | Lớp | Thuộc tính | Thao tác | Quan hệ | Note | Cạnh cắt nhau | Kết quả |
|---|---|---|---|---|---|---|---|
| class_diagram_2 | 16 | 139 | 52 | 19 | 4 | 0 | ✅ 8/8 |

### ERD — `verify_more.ps1`

Đối chiếu từng bảng: **đủ cột, đúng nhóm (phần trên/dưới vạch `--`) và đúng thứ tự** — NOT NULL `*`, tên, kiểu, `PK/FK/U`, ghi chú, ràng buộc `«U» (user_id, reward_id)`; 19 quan hệ — đúng 2 bảng và **đúng bản số crow's foot ở cả 2 đầu**; 6 note đúng nội dung, neo đúng bảng; không hộp nào đè nhau, không đường nào xuyên qua bảng; chữ không tràn hộp (đầy nhất 95%).

| File | Bảng | Dòng cột | Quan hệ | Note | Cạnh cắt nhau | Kết quả |
|---|---|---|---|---|---|---|
| 01_erd | 16 | 140 | 19 | 6 | 0 | ✅ 8/8 |

> Class diagram và ERD dùng **cùng bố cục lưới** (cùng vị trí cho cùng thực thể) để dễ đối chiếu: hàng 1 hội thoại + game, hàng 2 `users` ở trung tâm, hàng 3–4 XP/phần thưởng và bảng hỗ trợ. Các quan hệ từ `users` xuống hàng dưới đi theo "quạt" có điểm gấp so le (đích xa rẽ sớm hơn) nên không cắt nhau. Màu header = module (chú giải trong sơ đồ).

## E. Kết quả cuối

| Hạng mục | Kết quả |
|---|---|
| Số sơ đồ chuyển đổi | **11 / 11** `.puml` → `.drawio` |
| Kiểm tra luồng & logic | **11 / 11 đạt**, tổng **178 mục kiểm tra**, 0 lỗi (chạy lại toàn bộ sau khi hoàn thiện bộ kiểm tra) |
| Folder gốc `ERD_UML/` | **Không thay đổi** — 14 / 14 file trùng SHA-256 với `original_hashes.txt`, không thêm/xóa file |
| Cạnh cắt nhau | 0 ở 10 sơ đồ; 11 ở use case (giải thích ở mục Use Case) |
| Không chuyển | `class_diagram_2_drawio.mmd`, `class_diagram_2_mermaid.md` — không phải PlantUML, là bản sao Mermaid của `class_diagram_2.puml` (đã chuyển) |

**Lỗi phát hiện và sửa trong quá trình** (đều do `verify.ps1` bắt được trước khi chuyển file tiếp theo):
1. Use case: note mất style và chữ (biến `$s` trùng `$S` — PowerShell không phân biệt hoa/thường) ⇒ đổi tên biến.
2. Use case: đường actor nhắm vào tâm use case ⇒ đi chéo qua use case khác ⇒ chuyển sang bám mép phần tử.
3. Class: nội dung note bị thay bằng số (biến `$W` trùng `$w`) ⇒ đổi tên biến; quét toàn bộ script không còn cặp trùng nguy hiểm.
4. ERD: chữ cột hiển thị đúng; lỗi nằm ở bộ kiểm tra (nhận diện dòng nối tiếp, so khớp `U` không phân biệt hoa/thường) ⇒ sửa bộ kiểm tra.

## F. Tối ưu bố cục ERD & Class (đợt 2)

| # | Task | Trạng thái | Kiểm tra |
|---|---|---|---|
| F.1 | Bỏ khoảng trắng thừa trong bảng: rộng theo chữ thật (Consolas 11 px ≈ 6.1 px/ký tự + lề 14 px), dòng 14 px thay 16 px, header 24 px, vạch ngăn 6 px | ☑ | ☑ chữ không tràn (đầy nhất 98%), không dòng nào bị cắt |
| F.2 | Sắp lại vị trí: 5 cột, mỗi cột rộng theo bảng rộng nhất của cột; `app_settings` nối ngang cạnh trái `users`; `feedback` sang trái hàng dưới; note đặt vào ô trống sẵn có; chú giải vào góc dưới phải | ☑ | ☑ không đè nhau (kể cả chú giải/tiêu đề), không đường nào xuyên bảng, **0 chỗ cắt nhau** |
| F.3 | Giữ nguyên nội dung & liên kết | ☑ | ☑ `verify.ps1` 8/8 cho cả 2 file (từng cột/thuộc tính/thao tác, 19 quan hệ, bản số, 6 + 4 note) |
| F.4 | Không ảnh hưởng sơ đồ khác, folder gốc nguyên vẹn | ☑ | ☑ 11/11 sơ đồ vẫn đạt; `ERD_UML/` 14/14 trùng SHA-256 |

| File | Trang trước | Trang sau | Diện tích còn |
|---|---|---|---|
| 01_erd.drawio | 3498 × 2515 | **2461 × 1898** | 53% |
| class_diagram_2.drawio | 4450 × 2030 | **2629 × 1650** | 48% |

## G. Cập nhật OD-16 — đổi Backend/Web Admin sang ASP.NET Core (13/11/2026)

| # | Task | Trạng thái | Kiểm tra |
|---|---|---|---|
| G.1 | `ERD_UML/04_seq_ask_question.puml`: lifeline `Backend API (Next.js Route Handlers)` ⇒ `Backend API (ASP.NET Core Web API)` | ☑ | ☑ sinh lại bằng `build.ps1`; `verify.ps1` **21/21**; so với bản cũ chỉ khác đúng 1 nhãn lifeline |
| G.2 | `ERD_UML/07_seq_fcm_notification.puml`: `Admin Web (ASP.NET Core MVC)`, `Scheduler (Hangfire job)`, `Backend (NotificationService)`; message 2 = `NotificationsController.Create … ⇒ NotificationService.CreateAsync`; message 9 ghi Hangfire recurring job | ☑ | ☑ sinh lại; `verify.ps1` **20/20**; chỉ đổi nhãn (vị trí dịch theo chiều cao chữ), không mất chỉnh tay |
| G.3 | `ERD_UML/00_README.md`: dòng Stack ghi ASP.NET Core MVC + Web API + EF Core (OD-16) | ☑ | — |
| G.4 | `_generator/original_hashes.txt`: cập nhật SHA-256 của 3 file nguồn đã sửa (00_README, 04, 07) | ☑ | ☑ các file nguồn còn lại không đổi |
