package com.example.ex3.service;

import com.example.ex3.entity.IncidentReport;
import com.example.ex3.enums.IncidentUrgency;
import com.example.ex3.exception.IncidentValidationException;
import com.example.ex3.repository.IncidentRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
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

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class IncidentETLServiceTest {

    @Mock
    private ChatModel chatModel;

    @Mock
    private IncidentRepository repository;

    private ObjectMapper objectMapper;
    private IncidentETLService service;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        service = new IncidentETLService(chatModel, repository, objectMapper);
    }

    private void mockChatModelResponse(String responseText) {
        Generation generation = new Generation(new AssistantMessage(responseText));
        ChatResponse chatResponse = new ChatResponse(List.of(generation));
        when(chatModel.call(any(Prompt.class))).thenReturn(chatResponse);
    }

    @Test
    @DisplayName("Case 1: Xử lý thành công khi AI trả về JSON bọc trong Markdown Code Block ```json ... ```")
    void testProcessReport_Success_WithMarkdownCodeBlock() {
        String rawMessage = "Tài xế Nguyễn Văn A báo: Đơn hàng ORD-12345 bị nổ lốp xe 29A-12345 trên cao tốc, cần hỗ trợ gấp!";
        String aiResponseWithMarkdown = """
            ```json
            {
              "orderCode": "ORD-12345",
              "licensePlate": "29A-12345",
              "incidentType": "NO_LOP_XE",
              "urgency": "HIGH"
            }
            ```
            """;

        mockChatModelResponse(aiResponseWithMarkdown);

        when(repository.save(any(IncidentReport.class))).thenAnswer(invocation -> {
            IncidentReport input = invocation.getArgument(0);
            input.setId(1L);
            return input;
        });

        IncidentReport result = service.processReport(rawMessage);

        assertNotNull(result);
        assertEquals(1L, result.getId());
        assertEquals("ORD-12345", result.getOrderCode());
        assertEquals("29A-12345", result.getLicensePlate());
        assertEquals("NO_LOP_XE", result.getIncidentType());
        assertEquals(IncidentUrgency.HIGH, result.getUrgency());

        verify(repository, times(1)).save(any(IncidentReport.class));
    }

    @Test
    @DisplayName("Case 2: Thành công khi AI trả về phản hồi kèm văn bản hội thoại (Conversational Text)")
    void testProcessReport_Success_WithConversationalText() {
        String rawMessage = "Xe 51F-67890 chở đơn DH-99882 bị hỏng máy, mức độ cực kỳ khẩn cấp";
        String aiResponse = """
            Chào bạn, dưới đây là kết quả phân tích sự cố:
            ```json
            {
              "orderCode": "DH-99882",
              "licensePlate": "51F-67890",
              "incidentType": "HONG_MAY",
              "urgency": "CRITICAL"
            }
            ```
            Vui lòng xem xét xử lý.
            """;

        mockChatModelResponse(aiResponse);

        when(repository.save(any(IncidentReport.class))).thenAnswer(invocation -> {
            IncidentReport input = invocation.getArgument(0);
            input.setId(2L);
            return input;
        });

        IncidentReport result = service.processReport(rawMessage);

        assertNotNull(result);
        assertEquals("DH-99882", result.getOrderCode());
        assertEquals("51F-67890", result.getLicensePlate());
        assertEquals(IncidentUrgency.CRITICAL, result.getUrgency());
        verify(repository, times(1)).save(any(IncidentReport.class));
    }

    @Test
    @DisplayName("Case 3: Thất bại do thiếu orderCode (orderCode là null) - Defensive Validation chặn trước khi lưu DB")
    void testProcessReport_FailsWhenOrderCodeIsNull() {
        String rawMessage = "Xe 29A-55555 bị trượt bánh xích";
        String aiResponse = """
            {
              "orderCode": null,
              "licensePlate": "29A-55555",
              "incidentType": "TRUOT_BANH",
              "urgency": "MEDIUM"
            }
            """;

        mockChatModelResponse(aiResponse);

        IncidentValidationException exception = assertThrows(IncidentValidationException.class, () -> {
            service.processReport(rawMessage);
        });

        assertTrue(exception.getMessage().contains("orderCode"));
        verify(repository, never()).save(any(IncidentReport.class));
    }

    @Test
    @DisplayName("Case 4: Thất bại do licensePlate sai định dạng regex - Defensive Validation chặn trước khi lưu DB")
    void testProcessReport_FailsWhenLicensePlateInvalid() {
        String rawMessage = "Đơn ORD-11111 gặp sự cố va chạm xe không rõ biển số";
        String aiResponse = """
            {
              "orderCode": "ORD-11111",
              "licensePlate": "INVALID_BIEN_SO_12345",
              "incidentType": "VA_CHAM",
              "urgency": "HIGH"
            }
            """;

        mockChatModelResponse(aiResponse);

        IncidentValidationException exception = assertThrows(IncidentValidationException.class, () -> {
            service.processReport(rawMessage);
        });

        assertTrue(exception.getMessage().contains("licensePlate") || exception.getMessage().contains("Biển số xe"));
        verify(repository, never()).save(any(IncidentReport.class));
    }

    @Test
    @DisplayName("Case 5: Thất bại do urgency không thuộc danh sách hợp lệ [LOW, MEDIUM, HIGH, CRITICAL]")
    void testProcessReport_FailsWhenUrgencyInvalid() {
        String rawMessage = "Đơn ORD-22222 xe 30H-12345 bị xước xe nhẹ";
        String aiResponse = """
            {
              "orderCode": "ORD-22222",
              "licensePlate": "30H-12345",
              "incidentType": "XUOC_XE",
              "urgency": "EXTREMELY_URGENT"
            }
            """;

        mockChatModelResponse(aiResponse);

        IncidentValidationException exception = assertThrows(IncidentValidationException.class, () -> {
            service.processReport(rawMessage);
        });

        assertTrue(exception.getMessage().contains("urgency") || exception.getMessage().contains("Mức độ khẩn cấp"));
        verify(repository, never()).save(any(IncidentReport.class));
    }
}
