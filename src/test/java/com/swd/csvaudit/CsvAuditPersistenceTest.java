package com.swd.csvaudit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class CsvAuditPersistenceTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuditRecordRepository auditRecordRepository;

    @BeforeEach
    void clearAuditRecords() {
        auditRecordRepository.deleteAll();
    }

    @Test
    void savesAuditAndExposesItFromAuditsEndpoint() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "people.csv",
                "text/csv",
                "name,age\nAda,36\n".getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/api/csv/analyze").file(file))
                .andExpect(status().isOk());

        assertEquals(1, auditRecordRepository.count());
        AuditRecord savedRecord = auditRecordRepository.findAllByOrderByCreatedAtDescIdDesc().get(0);
        assertEquals("people.csv", savedRecord.getFileName());
        assertEquals(1, savedRecord.getTotalRows());
        assertEquals(0, savedRecord.getErrorCount());

        mockMvc.perform(get("/api/audits"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].fileName").value("people.csv"));
    }
}
