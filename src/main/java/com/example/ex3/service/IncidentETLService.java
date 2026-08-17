package com.example.ex3.service;

import com.example.ex3.dto.IncidentExtraction;
import com.example.ex3.entity.IncidentReport;
import com.example.ex3.enums.IncidentUrgency;
import com.example.ex3.exception.IncidentETLException;
import com.example.ex3.exception.IncidentValidationException;
import com.example.ex3.repository.IncidentRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@Slf4j
public class IncidentETLService {

    private final ChatModel chatModel;
    private final IncidentRepository repository;
    private final ObjectMapper objectMapper;

    @Autowired
    public IncidentETLService(ChatModel chatModel, IncidentRepository repository) {
        this(chatModel, repository, new ObjectMapper());
    }

    public IncidentETLService(ChatModel chatModel, IncidentRepository repository, ObjectMapper objectMapper) {
        this.chatModel = chatModel;
        this.repository = repository;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
    }

    private static final Pattern MARKDOWN_JSON_PATTERN = Pattern.compile("```(?:json)?\\s*([\\s\\S]*?)\\s*```", Pattern.CASE_INSENSITIVE);
    private static final Pattern LICENSE_PLATE_PATTERN = Pattern.compile("^[0-9]{2}[A-Z0-9]{1,2}[-\\s]?[0-9]{4,5}$", Pattern.CASE_INSENSITIVE);
    private static final Pattern ORDER_CODE_PATTERN = Pattern.compile("^[a-zA-Z0-9_-]{3,50}$");

    @Transactional(rollbackFor = Exception.class)
    public IncidentReport processReport(String rawMessage) {
        log.info("==> [ETL START] Tiếp nhận tin nhắn sự cố thô: [{}]", rawMessage);

        if (rawMessage == null || rawMessage.trim().isEmpty()) {
            log.error("❌ [ETL ERROR] Tin nhắn sự cố rỗng (null hoặc blank)");
            throw new IncidentValidationException("Tin nhắn sự cố không được để trống.");
        }

        String rawResponse = null;
        String cleanedJson = null;

        try {
            BeanOutputConverter<IncidentExtraction> converter = new BeanOutputConverter<>(IncidentExtraction.class);
            String formatInstructions = converter.getFormat();

            String promptContent = String.format(
                "Bạn là trợ lý AI trích xuất thông tin sự cố giao hàng của tài xế.\n" +
                "Hãy phân tích tin nhắn sự cố sau đây và trả về định dạng JSON chính xác theo hướng dẫn:\n" +
                "Tin nhắn: \"%s\"\n\n%s",
                rawMessage.trim(), formatInstructions
            );

            Prompt prompt = new Prompt(promptContent);
            log.debug("Đang gửi yêu cầu phân tích tới AI ChatModel...");

            rawResponse = chatModel.call(prompt).getResult().getOutput().getText();
            log.debug("Nhận phản hồi thô từ AI (Raw Response): [{}]", rawResponse);

            cleanedJson = cleanAiResponse(rawResponse);
            log.debug("Chuỗi JSON sau khi làm sạch: [{}]", cleanedJson);

            IncidentExtraction dto = parseJsonToDTO(cleanedJson);
            log.info("AI trích xuất thành công DTO: {}", dto);

            validateExtraction(dto, rawMessage, cleanedJson);
            log.info("Kiểm chứng phòng thủ (Defensive Validation) HỢP LỆ cho đơn hàng: [{}]", dto.orderCode());

            IncidentReport entity = IncidentReport.builder()
                .orderCode(dto.orderCode().trim())
                .licensePlate(dto.licensePlate().trim().toUpperCase())
                .incidentType(dto.incidentType().trim())
                .urgency(IncidentUrgency.fromString(dto.urgency()))
                .rawMessage(rawMessage)
                .build();

            IncidentReport savedReport = repository.save(entity);
            log.info("<== [ETL SUCCESS] Đã lưu IncidentReport vào DB thành công với ID: [{}], orderCode: [{}], licensePlate: [{}], urgency: [{}]",
                savedReport.getId(), savedReport.getOrderCode(), savedReport.getLicensePlate(), savedReport.getUrgency());

            return savedReport;

        } catch (IncidentValidationException e) {
            log.error("❌ [ETL VALIDATION ERROR] Dữ liệu từ AI không vượt qua kiểm chứng phòng thủ. Lỗi: {}. Context - RawMessage: [{}], CleanedJson: [{}]",
                e.getMessage(), rawMessage, cleanedJson);
            throw e;
        } catch (Exception e) {
            log.error("❌ [ETL SYSTEM ERROR] Lỗi không mong muốn trong quy trình ETL. Context - RawMessage: [{}], RawResponse: [{}], Error: {}",
                rawMessage, rawResponse, e.getMessage(), e);
            throw new IncidentETLException("Lỗi xử lý ETL sự cố: " + e.getMessage(), e);
        }
    }

    public String cleanAiResponse(String rawResponse) {
        if (rawResponse == null || rawResponse.trim().isEmpty()) {
            throw new IncidentETLException("Phản hồi từ AI trả về rỗng.");
        }

        String trimmed = rawResponse.trim();

        Matcher matcher = MARKDOWN_JSON_PATTERN.matcher(trimmed);
        if (matcher.find()) {
            String extracted = matcher.group(1).trim();
            if (!extracted.isEmpty()) {
                return extracted;
            }
        }

        int firstBrace = trimmed.indexOf('{');
        int lastBrace = trimmed.lastIndexOf('}');
        if (firstBrace != -1 && lastBrace != -1 && lastBrace > firstBrace) {
            return trimmed.substring(firstBrace, lastBrace + 1).trim();
        }

        return trimmed;
    }

    private IncidentExtraction parseJsonToDTO(String cleanedJson) {
        try {
            return objectMapper.readValue(cleanedJson, IncidentExtraction.class);
        } catch (Exception e) {
            log.error("Không thể deserialize JSON sang IncidentExtraction. JsonContent: [{}]", cleanedJson, e);
            throw new IncidentETLException("Lỗi phân tích cú pháp JSON từ phản hồi AI: " + e.getMessage(), e);
        }
    }

    public void validateExtraction(IncidentExtraction dto, String rawMessage, String cleanedJson) {
        if (dto == null) {
            throw new IncidentValidationException("Đối tượng DTO trích xuất từ AI là null.");
        }

        if (dto.orderCode() == null || dto.orderCode().trim().isEmpty()) {
            throw new IncidentValidationException("Mã đơn hàng (orderCode) không được để trống hoặc null.");
        }
        if (!ORDER_CODE_PATTERN.matcher(dto.orderCode().trim()).matches()) {
            throw new IncidentValidationException(
                String.format("Mã đơn hàng '%s' không đúng định dạng cho phép (3-50 ký tự chữ, số, gạch nối).", dto.orderCode())
            );
        }

        if (dto.licensePlate() == null || dto.licensePlate().trim().isEmpty()) {
            throw new IncidentValidationException("Biển số xe (licensePlate) không được để trống hoặc null.");
        }
        if (!LICENSE_PLATE_PATTERN.matcher(dto.licensePlate().trim()).matches()) {
            throw new IncidentValidationException(
                String.format("Biển số xe '%s' không đúng định dạng biển số xe hợp lệ (ví dụ: 29A-12345, 51F-9876).", dto.licensePlate())
            );
        }

        if (dto.incidentType() == null || dto.incidentType().trim().isEmpty()) {
            throw new IncidentValidationException("Loại sự cố (incidentType) không được để trống hoặc null.");
        }

        if (dto.urgency() == null || dto.urgency().trim().isEmpty()) {
            throw new IncidentValidationException("Mức độ khẩn cấp (urgency) không được để trống hoặc null.");
        }
        if (!IncidentUrgency.isValid(dto.urgency())) {
            throw new IncidentValidationException(
                String.format("Mức độ khẩn cấp '%s' không hợp lệ. Danh sách chấp nhận: [LOW, MEDIUM, HIGH, CRITICAL].", dto.urgency())
            );
        }
    }
}
