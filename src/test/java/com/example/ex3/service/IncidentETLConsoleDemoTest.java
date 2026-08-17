package com.example.ex3.service;

import com.example.ex3.entity.IncidentReport;
import com.example.ex3.exception.IncidentValidationException;
import com.example.ex3.repository.IncidentRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@Slf4j
@ExtendWith(MockitoExtension.class)
class IncidentETLConsoleDemoTest {

    @Mock
    private ChatModel chatModel;

    @Mock
    private IncidentRepository repository;

    private IncidentETLService service;

    @BeforeEach
    void setUp() {
        service = new IncidentETLService(chatModel, repository, new ObjectMapper());
    }

    private void mockChatModelResponse(String responseText) {
        Generation generation = new Generation(new AssistantMessage(responseText));
        ChatResponse chatResponse = new ChatResponse(List.of(generation));
        when(chatModel.call(any(Prompt.class))).thenReturn(chatResponse);
    }

    @Test
    @DisplayName("DEMO 1: Luồng xử lý thành công - Tự động làm sạch Markdown block và lưu DB")
    void demoSuccessWithMarkdownCleaning() {
        System.out.println("\n==========================================================================================");
        System.out.println(">>> [KỊCH BẢN 1] AI TRẢ VỀ JSON BỊ BỌC BỞI MARKDOWN BLOCK ```json ... ``` (THÀNH CÔNG)");
        System.out.println("==========================================================================================");

        String rawMessage = "Tài xế Nguyễn Văn Hải báo: Đơn hàng ORD-88392, xe 29A-12345 bị hỏng lốp trên đèo Hải Vân, cần cứu hộ gấp!";
        String rawAiMarkdown = """
            ```json
            {
              "orderCode": "ORD-88392",
              "licensePlate": "29A-12345",
              "incidentType": "HONG_LOP_XE",
              "urgency": "HIGH"
            }
            ```
            """;

        mockChatModelResponse(rawAiMarkdown);

        when(repository.save(any(IncidentReport.class))).thenAnswer(inv -> {
            IncidentReport entity = inv.getArgument(0);
            entity.setId(101L);
            return entity;
        });

        IncidentReport report = service.processReport(rawMessage);
        System.out.println("===> KẾT QUẢ: Đã lưu bản ghi ID: " + report.getId() + " | Đơn: " + report.getOrderCode() + " | Biển số: " + report.getLicensePlate() + " | Mức độ: " + report.getUrgency());
    }

    @Test
    @DisplayName("DEMO 2: Luồng xử lý thành công - AI trả về lời thoại + Markdown JSON")
    void demoSuccessWithConversationalText() {
        System.out.println("\n==========================================================================================");
        System.out.println(">>> [KỊCH BẢN 2] AI TRẢ VỀ LỜI THOẠI RÂU RIA KÈM MARKDOWN JSON (THÀNH CÔNG)");
        System.out.println("==========================================================================================");

        String rawMessage = "Xe tải 51F-67890 giao đơn DH-55441 bị va chạm nhẹ ở ngã tư, hàng hóa an toàn.";
        String rawAiText = """
            Chào điều phối viên, tôi đã phân tích sự cố của tài xế như sau:
            ```json
            {
              "orderCode": "DH-55441",
              "licensePlate": "51F-67890",
              "incidentType": "VA_CHAM_GIAO_THONG",
              "urgency": "MEDIUM"
            }
            ```
            Vui lòng liên hệ tài xế để hỗ trợ.
            """;

        mockChatModelResponse(rawAiText);

        when(repository.save(any(IncidentReport.class))).thenAnswer(inv -> {
            IncidentReport entity = inv.getArgument(0);
            entity.setId(102L);
            return entity;
        });

        IncidentReport report = service.processReport(rawMessage);
        System.out.println("===> KẾT QUẢ: Đã lưu bản ghi ID: " + report.getId() + " | Đơn: " + report.getOrderCode() + " | Biển số: " + report.getLicensePlate() + " | Mức độ: " + report.getUrgency());
    }

    @Test
    @DisplayName("DEMO 3: Luồng thất bại - Thiếu orderCode (null) -> Bị chặn bởi Defensive Validation & Rollback")
    void demoFailureMissingOrderCode() {
        System.out.println("\n==========================================================================================");
        System.out.println(">>> [KỊCH BẢN 3] DỮ LIỆU RÁC TỪ AI - THIẾU ORDER_CODE (NULL) -> DEFENSIVE VALIDATION CHẶN");
        System.out.println("==========================================================================================");

        String rawMessage = "Tài xế báo xe 30H-99999 bị chết máy giữa đường.";
        String rawAiJson = """
            ```json
            {
              "orderCode": null,
              "licensePlate": "30H-99999",
              "incidentType": "CHET_MAY",
              "urgency": "LOW"
            }
            ```
            """;

        mockChatModelResponse(rawAiJson);

        try {
            service.processReport(rawMessage);
        } catch (IncidentValidationException e) {
            System.out.println("===> KẾT QUẢ BẮT LỖI PHÒNG THỦ: " + e.getMessage());
            System.out.println("===> TRANSACTION ĐÃ ROLLBACK AN TOÀN, KHÔNG GÂY LỖI DATABASE NOT NULL!");
        }
    }

    @Test
    @DisplayName("DEMO 4: Luồng thất bại - Biển số xe sai định dạng -> Bị chặn bởi Defensive Validation & Rollback")
    void demoFailureInvalidLicensePlate() {
        System.out.println("\n==========================================================================================");
        System.out.println(">>> [KỊCH BẢN 4] BIỂN SỐ XE SAI ĐỊNH DẠNG REGEX -> DEFENSIVE VALIDATION CHẶN");
        System.out.println("==========================================================================================");

        String rawMessage = "Đơn ORD-99999 bị tai nạn bởi xe máy không biển số rõ ràng.";
        String rawAiJson = """
            ```json
            {
              "orderCode": "ORD-99999",
              "licensePlate": "KHONG_RO_BIEN_SO_XE",
              "incidentType": "TAI_NAN",
              "urgency": "CRITICAL"
            }
            ```
            """;

        mockChatModelResponse(rawAiJson);

        try {
            service.processReport(rawMessage);
        } catch (IncidentValidationException e) {
            System.out.println("===> KẾT QUẢ BẮT LỖI PHÒNG THỦ: " + e.getMessage());
            System.out.println("===> TRANSACTION ĐÃ ROLLBACK AN TOÀN, KHÔNG LƯU BIỂN SỐ RÁC VÀO DB!");
        }
    }

    @Test
    @DisplayName("DEMO 5: Luồng thất bại - Mức độ khẩn cấp (Urgency) sai enum -> Bị chặn bởi Defensive Validation & Rollback")
    void demoFailureInvalidUrgency() {
        System.out.println("\n==========================================================================================");
        System.out.println(">>> [KỊCH BẢN 5] MỨC ĐỘ KHẨN CẤP SAI ENUM -> DEFENSIVE VALIDATION CHẶN");
        System.out.println("==========================================================================================");

        String rawMessage = "Đơn ORD-77777 xe 29A-88888 cần trợ giúp.";
        String rawAiJson = """
            ```json
            {
              "orderCode": "ORD-77777",
              "licensePlate": "29A-88888",
              "incidentType": "XUOC_SON",
              "urgency": "SIEU_KHAN_CAP_115"
            }
            ```
            """;

        mockChatModelResponse(rawAiJson);

        try {
            service.processReport(rawMessage);
        } catch (IncidentValidationException e) {
            System.out.println("===> KẾT QUẢ BẮT LỖI PHÒNG THỦ: " + e.getMessage());
            System.out.println("===> TRANSACTION ĐÃ ROLLBACK AN TOÀN, BẢO ĐẢM TÍNH TOÀN VẸN DỮ LIỆU!");
        }
    }
}
