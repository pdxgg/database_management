package com.pdx.my_db_app.backup;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

@RestController
@RequestMapping("/api/connections/{connectionId}/backup")
public class BackupController {
    private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd-HH-mm");
    private final BackupService service;

    public BackupController(BackupService service) {
        this.service = service;
    }

    @GetMapping
    public org.springframework.http.ResponseEntity<StreamingResponseBody> backup(@PathVariable String connectionId) {
        String filename = "mysql-backup-" + LocalDateTime.now().format(FILE_TIME) + ".sql";
        StreamingResponseBody body = output -> {
            try {
                service.backup(connectionId, output);
            } catch (Exception exception) {
                if (exception instanceof java.io.IOException ioException) throw ioException;
                throw new java.io.IOException("备份生成失败", exception);
            }
        };
        return org.springframework.http.ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.parseMediaType("application/sql;charset=UTF-8"))
                .body(body);
    }

    @PostMapping(value = "/restore", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public BackupRepository.RestoreSummary restore(@PathVariable String connectionId, @RequestPart("file") MultipartFile file) throws Exception {
        return service.restore(connectionId, file);
    }
}
