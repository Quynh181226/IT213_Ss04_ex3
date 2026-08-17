package com.example.ex3.repository;

import com.example.ex3.entity.IncidentReport;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface IncidentRepository extends JpaRepository<IncidentReport, Long> {
    List<IncidentReport> findByOrderCode(String orderCode);
    List<IncidentReport> findByLicensePlate(String licensePlate);
}
