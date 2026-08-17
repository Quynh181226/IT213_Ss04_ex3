package com.example.ex3.service;

import com.example.ex3.entity.IncidentReport;
import com.example.ex3.enums.IncidentUrgency;
import com.example.ex3.exception.IncidentValidationException;
import com.example.ex3.repository.IncidentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@SpringBootTest
class IncidentETLServiceIntegrationTest {

    @Autowired
    private IncidentETLService incidentETLService;

    @Autowired
    private IncidentRepository incidentRepository;

    @MockitoBean
    private ChatModel chatModel;

    @BeforeEach
    void setUp() {
        incidentRepository.deleteAll();
    }

    private void mockChatModelResponse(String responseText) {
        Generation generation = new Generation(new AssistantMessage(responseText));
        ChatResponse chatResponse = new ChatResponse(List.of(generation));
        when(chatModel.call(any(Prompt.class))).thenReturn(chatResponse);
    }

    @Test
    @DisplayName("Integration Test 1: Luồng thành công - Lưu vào DB H2 thực tế")
    void testIntegration_Success() {
        String rawMessage = "Tài xế báo sự cố: Đơn ORD-88990, xe tải 29A-99999 bị hỏng phanh, mức độ khẩn cấp HIGH";
        String aiResponse = """
            ```json
            {
              "orderCode": "ORD-88990",
              "licensePlate": "29A-99999",
              "incidentType": "HONG_PHANH",
              "urgency": "HIGH"
            }
            ```
            """;

        mockChatModelResponse(aiResponse);

        IncidentReport saved = incidentETLService.processReport(rawMessage);

        assertNotNull(saved.getId());
        assertEquals("ORD-88990", saved.getOrderCode());
        assertEquals("29A-99999", saved.getLicensePlate());
        assertEquals(IncidentUrgency.HIGH, saved.getUrgency());

        // Kiểm tra thực tế trong DB H2
        List<IncidentReport> all = incidentRepository.findAll();
        assertEquals(1, all.size());
        assertEquals("ORD-88990", all.get(0).getOrderCode());
    }

    @Test
    @DisplayName("Integration Test 2: Rollback Transaction khi Defensive Validation ném ngoại lệ")
    void testIntegration_RollbackOnValidationError() {
        String rawMessage = "Tài xế báo sự cố: xe 29A-12345 bị hỏng nhưng không nhớ mã đơn";
        String aiResponse = """
            ```json
            {
              "orderCode": null,
              "licensePlate": "29A-12345",
              "incidentType": "HONG_XE",
              "urgency": "LOW"
            }
            ```
            """;

        mockChatModelResponse(aiResponse);

        assertThrows(IncidentValidationException.class, () -> {
            incidentETLService.processReport(rawMessage);
        });

        // Đảm bảo không có bản ghi nào bị ghi vào DB (Rollback hoàn toàn)
        List<IncidentReport> all = incidentRepository.findAll();
        assertEquals(0, all.size(), "DB phải trống do transaction đã rollback!");
    }
}
