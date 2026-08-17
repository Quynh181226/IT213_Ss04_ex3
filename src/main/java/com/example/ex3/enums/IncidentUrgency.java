package com.example.ex3.enums;

public enum IncidentUrgency {
    LOW,
    MEDIUM,
    HIGH,
    CRITICAL;

    public static boolean isValid(String value) {
        if (value == null || value.trim().isEmpty()) {
            return false;
        }
        for (IncidentUrgency urgency : values()) {
            if (urgency.name().equalsIgnoreCase(value.trim())) {
                return true;
            }
        }
        return false;
    }

    public static IncidentUrgency fromString(String value) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException("Urgency không được để trống.");
        }
        for (IncidentUrgency urgency : values()) {
            if (urgency.name().equalsIgnoreCase(value.trim())) {
                return urgency;
            }
        }
        throw new IllegalArgumentException("Mức độ khẩn cấp không hợp lệ: " + value + ". Chấp nhận: LOW, MEDIUM, HIGH, CRITICAL");
    }
}
