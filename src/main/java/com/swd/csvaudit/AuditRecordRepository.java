package com.swd.csvaudit;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface AuditRecordRepository extends JpaRepository<AuditRecord, Long> {

    List<AuditRecord> findAllByOrderByCreatedAtDescIdDesc();
}
