package com.pdx.my_db_app;

import com.pdx.my_db_app.generator.CodeGeneratorRepository;
import com.pdx.my_db_app.generator.CodeGeneratorService;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertTrue;
class CodeGeneratorServiceTests {
    @Test
    void generatesBackendFrontendAndReadme() throws Exception {
        CodeGeneratorRepository.TableMeta table = new CodeGeneratorRepository.TableMeta(
                "sys_user", "id", List.of(
                new CodeGeneratorRepository.ColumnMeta("id", "BIGINT", Types.BIGINT, 20, false, true, true, "ID"),
                new CodeGeneratorRepository.ColumnMeta("user_name", "VARCHAR", Types.VARCHAR, 100, false, false, false, "Name")
        ));
        CodeGeneratorRepository repository = new CodeGeneratorRepository(null) {
            @Override
            public List<TableMeta> loadTables(String connectionId, String database, List<String> tableNames) {
                return List.of(table);
            }
        };

        byte[] zip = new CodeGeneratorService(repository).generate("connection", "demo",
                new CodeGeneratorService.GenerateRequest(List.of("sys_user"), "com.example.app", "system", "sys_", "tester"));

        List<String> entries = new ArrayList<>();
        try (ZipInputStream input = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry entry;
            while ((entry = input.getNextEntry()) != null) entries.add(entry.getName());
        }
        assertTrue(entries.contains("backend/src/main/java/com/example/app/system/controller/UserController.java"));
        assertTrue(entries.contains("backend/src/main/java/com/example/app/system/service/UserService.java"));
        assertTrue(entries.contains("backend/src/main/java/com/example/app/system/repository/UserRepository.java"));
        assertTrue(entries.contains("frontend/src/views/system/user/index.vue"));
        assertTrue(entries.contains("README.md"));
    }
}
