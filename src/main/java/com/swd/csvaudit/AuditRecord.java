package com.swd.csvaudit;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "audit_records")
public class AuditRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "file_name", nullable = false)
    private String fileName;

    @Column(name = "total_rows", nullable = false)
    private int totalRows;

    @Column(name = "error_count", nullable = false)
    private int errorCount;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected AuditRecord() {
    }

    public AuditRecord(String fileName, int totalRows, int errorCount) {
        this.fileName = fileName == null ? "unknown" : fileName;
        this.totalRows = totalRows;
        this.errorCount = errorCount;
        this.createdAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public String getFileName() {
        return fileName;
    }

    public int getTotalRows() {
        return totalRows;
    }

    public int getErrorCount() {
        return errorCount;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
