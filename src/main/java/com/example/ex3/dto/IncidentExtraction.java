package com.example.ex3.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;

public record IncidentExtraction(
    @JsonPropertyDescription("Mã đơn hàng liên quan đến sự cố (ví dụ: ORD-12345, DH-98765)")
    @JsonProperty("orderCode")
    String orderCode,

    @JsonPropertyDescription("Biển số xe của phương tiện gặp sự cố (ví dụ: 29A-12345, 51F-98765)")
    @JsonProperty("licensePlate")
    String licensePlate,

    @JsonPropertyDescription("Loại sự cố (ví dụ: TAI_NAN, HONG_XE, GIAO_HANG_TRE, THOI_TIET_XAU, HU_HONG_HANG_HOA)")
    @JsonProperty("incidentType")
    String incidentType,

    @JsonPropertyDescription("Mức độ khẩn cấp, bắt buộc thuộc một trong các giá trị: LOW, MEDIUM, HIGH, CRITICAL")
    @JsonProperty("urgency")
    String urgency
) {}
