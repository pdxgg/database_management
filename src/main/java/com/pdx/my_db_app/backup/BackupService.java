package com.pdx.my_db_app.backup;

import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.*;
import java.nio.charset.StandardCharsets;

@Service
public class BackupService {
    private final BackupRepository repository;

    public BackupService(BackupRepository repository) {
        this.repository = repository;
    }

    public BackupRepository.BackupSummary backup(String connectionId, OutputStream output) throws Exception {
        try (Writer writer = new BufferedWriter(new OutputStreamWriter(output, StandardCharsets.UTF_8))) {
            return repository.backup(connectionId, writer);
        }
    }

    public BackupRepository.RestoreSummary restore(String connectionId, MultipartFile file) throws Exception {
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("请选择 SQL 备份文件");
        String filename = file.getOriginalFilename();
        if (filename == null || !filename.toLowerCase().endsWith(".sql")) throw new IllegalArgumentException("只允许上传 .sql 备份文件");
        try (Reader reader = new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8)) {
            return repository.restore(connectionId, reader);
        }
    }
}
