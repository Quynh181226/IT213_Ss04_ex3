# BÁO CÁO PHÂN TÍCH DEFENSIVE VALIDATION & MINH CHỨNG THỰC TẾ

---

## PHẦN 1: TẠI SAO BẮT BUỘC PHẢI DÙNG DEFENSIVE VALIDATION?
*(Dù đã có JSON Schema / Format Instructions của Spring AI)*

Mặc dù Spring AI cung cấp `BeanOutputConverter` để định hướng cấu trúc đầu ra (JSON Schema) cho LLM, việc kiểm chứng dữ liệu phòng thủ thủ công (**Defensive Validation**) tại tầng ứng dụng vẫn là **bắt buộc** vì 4 lý do sau:

### 1. Format Instructions chỉ là "lời khuyên", không phải "ràng buộc cứng" (Hard Constraint)
- LLM hoạt động dựa trên mô hình xác suất từ ngữ, không phải trình biên dịch.
- Khi thông tin đầu vào bị thiếu hoặc mơ hồ, LLM hoàn toàn có thể:
  - Trả về `null` hoặc chuỗi rỗng `""` cho các trường bắt buộc (`orderCode`, `licensePlate`).
  - Bịa ra các giá trị nằm ngoài danh sách Enum cho phép (ví dụ: `SUPER_EMERGENCY`, `CAN_GAP` thay vì `[LOW, MEDIUM, HIGH, CRITICAL]`).

### 2. Tránh "Ô nhiễm dữ liệu" (Data Poisoning) vào hệ thống
- Nếu không kiểm tra regex biển số xe hay định dạng mã đơn hàng, dữ liệu rác (ví dụ biển số: `"xe_may_mau_do"`, mã đơn: `"chua_ro"`) sẽ lọt qua tầng parse JSON và được lưu vào cơ sở dữ liệu.
- Điều này sẽ làm sai lệch báo cáo và gây crash cho các dịch vụ downstream (điều phối cứu hộ, tính cước bảo hiểm, tổng đài).

### 3. Áp dụng nguyên lý "Thất bại sớm" (Fail-Fast) & Bảo vệ Database
- Ngăn chặn lỗi ngay tại tầng Service trước khi gửi câu lệnh xuống Database.
- Tránh việc Database quăng lỗi vi phạm ràng buộc `NOT NULL` / `DataIntegrityViolationException`, giúp tiết kiệm tài nguyên Database Connection Pool.

### 4. Truy vết lỗi đầy đủ ngữ cảnh (Contextual Logging & Human Fallback)
- Khi validation thất bại, hệ thống ghi nhận chính xác: *Tin nhắn gốc là gì? AI đã trả về JSON thế nào? Sai ở trường nào?*
- Từ đó dễ dàng kích hoạt cơ chế Rollback an toàn và chuyển tin nhắn lỗi sang điều phối viên xử lý thủ công.

---

## PHẦN 2: MINH CHỨNG CHẠY THỰC TẾ (CONSOLE LOGS)

Dưới đây là trích xuất log console thực tế chạy qua SLF4J từ bộ kiểm thử tự động, minh chứng rõ ràng 2 luồng: **Xử lý thành công** và **Chặn lỗi - Rollback an toàn**:

```log
==========================================================================================
>>> [KỊCH BẢN 1] AI TRẢ VỀ JSON BỊ BỌC BỞI MARKDOWN BLOCK ```json ... ``` (THÀNH CÔNG)
==========================================================================================
22:19:32.174 [Test worker] INFO  c.e.e.service.IncidentETLService - ==> [ETL START] Tiếp nhận tin nhắn sự cố thô: [Tài xế Nguyễn Văn Hải báo: Đơn hàng ORD-88392, xe 29A-12345 bị hỏng lốp trên đèo Hải Vân, cần cứu hộ gấp!]
22:19:32.179 [Test worker] INFO  c.e.e.service.IncidentETLService - AI trích xuất thành công DTO: IncidentExtraction[orderCode=ORD-88392, licensePlate=29A-12345, incidentType=HONG_LOP_XE, urgency=HIGH]
22:19:32.179 [Test worker] INFO  c.e.e.service.IncidentETLService - Kiểm chứng phòng thủ (Defensive Validation) HỢP LỆ cho đơn hàng: [ORD-88392]
22:19:32.180 [Test worker] INFO  c.e.e.service.IncidentETLService - <== [ETL SUCCESS] Đã lưu IncidentReport vào DB thành công với ID: [101], orderCode: [ORD-88392], licensePlate: [29A-12345], urgency: [HIGH]
===> KẾT QUẢ: Đã lưu bản ghi ID: 101 | Đơn: ORD-88392 | Biển số: 29A-12345 | Mức độ: HIGH

==========================================================================================
>>> [KỊCH BẢN 2] AI TRẢ VỀ LỜI THOẠI RÂU RIA KÈM MARKDOWN JSON (THÀNH CÔNG)
==========================================================================================
22:19:32.191 [Test worker] INFO  c.e.e.service.IncidentETLService - ==> [ETL START] Tiếp nhận tin nhắn sự cố thô: [Xe tải 51F-67890 giao đơn DH-55441 bị va chạm nhẹ ở ngã tư, hàng hóa an toàn.]
22:19:32.194 [Test worker] INFO  c.e.e.service.IncidentETLService - AI trích xuất thành công DTO: IncidentExtraction[orderCode=DH-55441, licensePlate=51F-67890, incidentType=VA_CHAM_GIAO_THONG, urgency=MEDIUM]
22:19:32.194 [Test worker] INFO  c.e.e.service.IncidentETLService - Kiểm chứng phòng thủ (Defensive Validation) HỢP LỆ cho đơn hàng: [DH-55441]
22:19:32.194 [Test worker] INFO  c.e.e.service.IncidentETLService - <== [ETL SUCCESS] Đã lưu IncidentReport vào DB thành công với ID: [102], orderCode: [DH-55441], licensePlate: [51F-67890], urgency: [MEDIUM]
===> KẾT QUẢ: Đã lưu bản ghi ID: 102 | Đơn: DH-55441 | Biển số: 51F-67890 | Mức độ: MEDIUM

==========================================================================================
>>> [KỊCH BẢN 3] DỮ LIỆU RÁC TỪ AI - THIẾU ORDER_CODE (NULL) -> DEFENSIVE VALIDATION CHẶN & ROLLBACK
==========================================================================================
22:19:32.184 [Test worker] INFO  c.e.e.service.IncidentETLService - ==> [ETL START] Tiếp nhận tin nhắn sự cố thô: [Tài xế báo xe 30H-99999 bị chết máy giữa đường.]
22:19:32.187 [Test worker] INFO  c.e.e.service.IncidentETLService - AI trích xuất thành công DTO: IncidentExtraction[orderCode=null, licensePlate=30H-99999, incidentType=CHET_MAY, urgency=LOW]
22:19:32.188 [Test worker] ERROR c.e.e.service.IncidentETLService - ❌ [ETL VALIDATION ERROR] Dữ liệu từ AI không vượt qua kiểm chứng phòng thủ. Lỗi: Mã đơn hàng (orderCode) không được để trống hoặc null.. Context - RawMessage: [Tài xế báo xe 30H-99999 bị chết máy giữa đường.], CleanedJson: [{
  "orderCode": null,
  "licensePlate": "30H-99999",
  "incidentType": "CHET_MAY",
  "urgency": "LOW"
}]
===> KẾT QUẢ BẮT LỖI PHÒNG THỦ: Mã đơn hàng (orderCode) không được để trống hoặc null.
===> TRANSACTION ĐÃ ROLLBACK AN TOÀN, KHÔNG GÂY LỖI DATABASE NOT NULL!

==========================================================================================
>>> [KỊCH BẢN 4] BIỂN SỐ XE SAI ĐỊNH DẠNG REGEX -> DEFENSIVE VALIDATION CHẶN & ROLLBACK
==========================================================================================
22:19:31.842 [Test worker] INFO  c.e.e.service.IncidentETLService - ==> [ETL START] Tiếp nhận tin nhắn sự cố thô: [Đơn ORD-99999 bị tai nạn bởi xe máy không biển số rõ ràng.]
22:19:32.147 [Test worker] INFO  c.e.e.service.IncidentETLService - AI trích xuất thành công DTO: IncidentExtraction[orderCode=ORD-99999, licensePlate=KHONG_RO_BIEN_SO_XE, incidentType=TAI_NAN, urgency=CRITICAL]
22:19:32.152 [Test worker] ERROR c.e.e.service.IncidentETLService - ❌ [ETL VALIDATION ERROR] Dữ liệu từ AI không vượt qua kiểm chứng phòng thủ. Lỗi: Biển số xe 'KHONG_RO_BIEN_SO_XE' không đúng định dạng biển số xe hợp lệ (ví dụ: 29A-12345, 51F-9876).. Context - RawMessage: [Đơn ORD-99999 bị tai nạn bởi xe máy không biển số rõ ràng.], CleanedJson: [{
  "orderCode": "ORD-99999",
  "licensePlate": "KHONG_RO_BIEN_SO_XE",
  "incidentType": "TAI_NAN",
  "urgency": "CRITICAL"
}]
===> KẾT QUẢ BẮT LỖI PHÒNG THỦ: Biển số xe 'KHONG_RO_BIEN_SO_XE' không đúng định dạng biển số xe hợp lệ (ví dụ: 29A-12345, 51F-9876).
===> TRANSACTION ĐÃ ROLLBACK AN TOÀN, KHÔNG LƯU BIỂN SỐ RÁC VÀO DB!

==========================================================================================
>>> [KỊCH BẢN 5] MỨC ĐỘ KHẨN CẤP SAI ENUM -> DEFENSIVE VALIDATION CHẶN & ROLLBACK
==========================================================================================
22:19:32.164 [Test worker] INFO  c.e.e.service.IncidentETLService - ==> [ETL START] Tiếp nhận tin nhắn sự cố thô: [Đơn ORD-77777 xe 29A-88888 cần trợ giúp.]
22:19:32.170 [Test worker] INFO  c.e.e.service.IncidentETLService - AI trích xuất thành công DTO: IncidentExtraction[orderCode=ORD-77777, licensePlate=29A-88888, incidentType=XUOC_SON, urgency=SIEU_KHAN_CAP_115]
22:19:32.170 [Test worker] ERROR c.e.e.service.IncidentETLService - ❌ [ETL VALIDATION ERROR] Dữ liệu từ AI không vượt qua kiểm chứng phòng thủ. Lỗi: Mức độ khẩn cấp 'SIEU_KHAN_CAP_115' không hợp lệ. Danh sách chấp nhận: [LOW, MEDIUM, HIGH, CRITICAL].. Context - RawMessage: [Đơn ORD-77777 xe 29A-88888 cần trợ giúp.], CleanedJson: [{
  "orderCode": "ORD-77777",
  "licensePlate": "29A-88888",
  "incidentType": "XUOC_SON",
  "urgency": "SIEU_KHAN_CAP_115"
}]
===> KẾT QUẢ BẮT LỖI PHÒNG THỦ: Mức độ khẩn cấp 'SIEU_KHAN_CAP_115' không hợp lệ. Danh sách chấp nhận: [LOW, MEDIUM, HIGH, CRITICAL].
===> TRANSACTION ĐÃ ROLLBACK AN TOÀN, BẢO ĐẢM TÍNH TOÀN VẸN DỮ LIỆU!
```
