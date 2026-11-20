# PHẦN D — XEM ẢNH/PDF TRONG LỊCH SỬ VÀ ÔN TẬP

## 1. Phạm vi và đối chiếu tài liệu

Theo 06: messages.local_attachment_uri là tệp B sao chép vào bộ nhớ app;
image_url là đường dẫn Storage, không mặc định là URL ảnh tải được.
Theo 09 mục 4.2: giai đoạn 1 chưa upload/tải lại Storage, không thêm API server.

Prototype m-ask/m-chat/m-history dùng thẻ tệp, ảnh, nền surface/teal và thao tác mở hội thoại.
Prototype chưa có màn phóng ảnh/đọc PDF riêng. Trình xem là phần mở rộng dùng cùng màu theme,
không thay bố cục Chat, bộ lọc History, hoặc màn ôn tập.

## 2. Luồng

- History → hội thoại Chat của B → chạm ảnh hoặc thẻ PDF.
- Bookmark → màn ôn tập của D → thẻ ảnh/PDF → chạm mở.
- Ảnh: thumbnail ở màn ôn tập, ảnh lớn có chụm hai ngón/chạm hai lần, kéo khi phóng,
  nút Thu nhỏ / Vừa màn hình / Phóng to. Giới hạn zoom 5 lần; không giải mã lại mỗi cử chỉ.
- PDF: hiển thị tên tệp, Trang trước / Trang sau và chỉ số trang. Đọc ngay trong app,
  không cần ứng dụng PDF ngoài; trang đang chọn giữ qua SavedStateHandle khi tạo lại VM.
- Đóng bằng nút × hoặc Back, trở lại hội thoại/vị trí cuộn hiện có.
- Mất tệp/hỏng/tệp rỗng/quá 5 MiB/PDF khóa: thông báo và Thử mở lại, giữ nguyên tin nhắn.
- image_url có nhưng không có local_attachment_uri: báo chưa có bản trên máy;
  không gọi Storage hay thử HTTP. content:// chưa được B sao chép cũng không được tải/mở trực tiếp.
  Không xin quyền ảnh, lưu trữ hoặc camera để đọc thư mục riêng của app.
- Tên gốc từ document picker hiện chưa được B lưu trong messages. Hiển thị tên tệp thực trên máy,
  có thể là UUID do B tạo; không đoán lại tên gốc hoặc thêm cột DB cho mục này.

## 3. Kiến trúc và tài nguyên

- IHistoryAttachmentRepository / HistoryAttachmentRepositoryImpl: đọc profile + message hiện tại
  bằng UID, xác minh đường dẫn chuẩn hóa nằm trong files/attachments, đọc header JPG/PNG/PDF.
  Đọc native decoder/PdfRenderer trên IO, kiểm lại owner/message trước trả kết quả.
- ReadHistoryAttachmentUseCase: kiểm đầu vào, giới hạn kích thước hiển thị.
  HistoryAttachmentViewModel quản lý trang/tải/lỗi/thử lại; UI chỉ gọi UseCase qua VM.
- HistoryAttachmentPage chỉ là kết quả hiển thị cục bộ, bitmap không serialize/backup.
- HistoryAttachmentDialog dùng chung ở Chat và Review, có guard không mở trùng khi bấm liên tiếp.
  Không thêm destination/Activity/intent xuất ra ngoài hoặc sửa manifest.
- Ảnh giải mã có downsample, giới hạn cạnh 1600 px ở trình xem và 480 px ở thumbnail,
  giới hạn ảnh nguồn 80 triệu pixel; xử lý EXIF camera. Không dùng bitmap gốc làm thumbnail.
- PDF chỉ render một trang/lần; đóng page/renderer/descriptor trong use kể cả khi lỗi.
  VM không giữ native renderer; adapter hủy job và bỏ bitmap khi recycle.
- Không thêm dependency, bảng/cột/version DB, Outbox, thao tác cộng XP hoặc sửa bookmark.
  B bổ sung callback mở tệp trong MessageAdapter/ChatFragment, giữ nghiệp vụ gửi/AI hiện có.
  Thumbnail Chat dùng Coil sẵn có, giới hạn 720 px, chỉ dùng đường dẫn local_attachment_uri;
  xóa request khi bind/recycle để tránh ảnh cũ và không decode ảnh gốc trên main.
  Coil 3 cần import coil3.request.error cho ảnh lỗi dạng resource; xem
  [API chính thức](https://coil-kt.github.io/coil/api/coil-core/coil3.request/index.html).
  Thiếu import sẽ resolve nhầm kotlin.error và có thể crash dù build thành công.

## 4. F31

Cửa sổ Dialog lấy window focus của Chat/Review. AnswerReviewObserver đã dừng khi root không còn focus,
nên thời gian xem ảnh/PDF không được tính thành thời gian đọc câu trả lời bị che.
Trở lại màn trả lời thì bộ đo tiếp tục theo nội dung AI đang nhìn thấy.
Không thêm XP khi mở/đóng/chuyển trang; Hoàn tất ôn tập vẫn là thao tác riêng.

## 5. Script dữ liệu mẫu

HistoryAttachmentSampleSeeder chỉ nằm trong src/debug; Hilt gọi từ FakeDataSeeder khi USE_FAKE_DATA=true.
Kiểm FakeAccount.USER_UID trước tạo tệp và trước ghi Room; tài khoản thật không được nạp.

Một hội thoại [Mẫu] Xem ảnh và PDF khi ôn tập, marker UID ổn định:
2a762af0-4ba3-4ee9-b3b5-6dbb0b677f1e.

- de_bai_mau.jpg vẽ cục bộ.
- tai_lieu_on_tap_mau.pdf có hai trang vẽ cục bộ.
- tep_da_xoa_mau.png cố ý không tạo để thử lỗi.
- Ba câu hỏi COMPLETED và ba câu trả lời mẫu, câu đầu bookmark.
  Không gọi AI/ghi quota, không tạo Outbox/XP hoặc sửa profile.
- CreatedAt lùi 21 ngày; updatedAt mới để dễ tìm. Tổng câu hỏi toàn lịch sử demo tăng 3,
  không lấy số liệu mẫu này làm tiến độ tài khoản thật.
- Chạy lại không nhân đôi/ghi đè hay tự sửa tệp đã mất. Không cần clear/gỡ app.
- Test truyền thư mục riêng; không chạm tệp demo đã cài.
  Constructor FakeDataSeeder(db) cũ trong test không tự nạp fixture này;
  Hilt production debug truyền seeder. Fixture có bộ test riêng.

## 6. Kiểm thử

HistoryAttachmentRepositoryTest: ảnh thật, file URI, EXIF/downsample, PDF nhiều trang, tệp bị xóa,
đường dẫn ngoài thư mục, HTTP/content/Storage, tệp rỗng/quá lớn/hỏng, profile/hội thoại bị xóa,
giữ XP/bookmark/Outbox.

HistoryAttachmentViewModelTest: khôi phục trang, chặn vượt biên, thử lại đúng trang lỗi,
đầu vào sai không gọi repository.
HistoryAttachmentSampleSeederTest: chỉ FakeAccount, nạp một lần, tệp thực/PDF hai trang,
giữ XP/Outbox và không sửa tệp cố ý bị thiếu.
HistoryAttachmentChatBindingTest: dựng/bind ô ảnh và PDF trên main, callback đúng UID,
recycle/tin nhắn chỉ có chữ không giữ ảnh cũ; bắt lỗi runtime ở cấu hình Coil.
ThemePaletteTest bổ sung inflate trình xem/thẻ tệp ở ba theme và hai chế độ sáng/tối.

Các test dùng Room riêng, không gọi AI. Cài đè APK bằng install -r -t, không uninstall/clear;
không dùng connectedDebugAndroidTest trên máy đang có demo.

## 7. Kết quả xác minh ngày 18/11/2026

- assembleDebug, assembleDebugAndroidTest và testDebugUnitTest đạt trên mã cuối.
- OPPO CPH2531: **OK (140 tests)** gồm 18 test tệp/VM/seeder/bind Chat mới và hồi quy
  XP/History/F31/Progress/cache F32/theme. Native decoder và PDF dùng tệp tự tạo, DB riêng.
- Kiểm tra trực tiếp: Chat không còn crash khi có ảnh; PDF mở từ Chat đúng tài liệu.
  Bookmark → Ôn tập có thumbnail ảnh; mở ảnh đầy đủ và nút Phóng to hoạt động.
  PDF chuyển Trang 1/2 → 2/2 đúng nội dung, nút biên bị khóa.
  Back đóng trình xem và giữ vị trí Ôn tập. Tệp thiếu hiện thông báo rõ và nút Thử mở lại.
- Dialog dùng cửa sổ focus riêng; F31 nền giữ nguyên điều kiện dừng khi mất focus.
  Không bấm Hoàn tất ôn tập/nhận thưởng hoặc gửi câu hỏi trong kiểm tra này.
- Fixture xuất hiện một lần trong History (8 hội thoại sau nạp), không tạo lại ở lần mở app kế tiếp.
  Hồ sơ demo giữ 117 XP/cấp 2, XP tuần 52.
- Đã sửa lỗi runtime ở cấu hình error resource của Coil 3 và thêm test bind ô Chat;
  kết quả 140 test ở trên là sau bản sửa. Không coi lần chạy 138 test trước đó là đủ kiểm tra UI.
- Không commit/push/merge; không chỉnh tài liệu Requirement của người dùng.
