package com.example.ex3.controller;

import com.example.ex3.entity.IncidentReport;
import com.example.ex3.service.IncidentETLService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/incidents")
@RequiredArgsConstructor
public class IncidentController {

    private final IncidentETLService incidentETLService;

    @PostMapping("/process")
    public ResponseEntity<?> processIncidentReport(@RequestBody Map<String, String> request) {
        String rawMessage = request.get("message");
        if (rawMessage == null || rawMessage.trim().isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Tham số 'message' không được để trống"));
        }

        try {
            IncidentReport report = incidentETLService.processReport(rawMessage);
            return ResponseEntity.ok(Map.of(
                "status", "SUCCESS",
                "message", "Xử lý và lưu sự cố thành công",
                "data", report
            ));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of(
                "status", "FAILED",
                "error", e.getMessage()
            ));
        }
    }
}
