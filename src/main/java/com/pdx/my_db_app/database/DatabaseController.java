package com.pdx.my_db_app.database;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/connections/{connectionId}")
public class DatabaseController {
    private final DatabaseService service;
    private final DataTransferService transferService;

    public DatabaseController(DatabaseService service, DataTransferService transferService) {
        this.service = service;
        this.transferService = transferService;
    }

    @GetMapping("/databases")
    List<String> databases(@PathVariable String connectionId) throws Exception {
        return service.databases(connectionId);
    }

    @GetMapping("/databases/{database}/tables")
    List<Map<String, Object>> tables(@PathVariable String connectionId, @PathVariable String database) throws Exception {
        return service.tables(connectionId, database);
    }

    @GetMapping("/databases/{database}/tables/{table}/columns")
    List<Map<String, Object>> columns(@PathVariable String connectionId, @PathVariable String database,
                                      @PathVariable String table) throws Exception {
        return service.columns(connectionId, database, table);
    }

    @GetMapping("/databases/{database}/tables/{table}/rows")
    Map<String, Object> rows(@PathVariable String connectionId, @PathVariable String database, @PathVariable String table,
                             @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "50") int size,
                             @RequestParam(required = false) String sort, @RequestParam(required = false) String direction,
                             @RequestParam(required = false) String search) throws Exception {
        return service.rows(connectionId, database, table, page, size, sort, direction, search);
    }

    @PostMapping("/databases/{database}/tables/{table}/rows")
    Map<String, Integer> insert(@PathVariable String connectionId, @PathVariable String database, @PathVariable String table,
                                @RequestBody Map<String, Object> values) throws Exception {
        return Map.of("affectedRows", service.insert(connectionId, database, table, values));
    }

    @PutMapping("/databases/{database}/tables/{table}/rows")
    Map<String, Integer> update(@PathVariable String connectionId, @PathVariable String database, @PathVariable String table,
                                @RequestBody DatabaseService.Mutation mutation) throws Exception {
        return Map.of("affectedRows", service.update(connectionId, database, table, mutation));
    }

    @DeleteMapping("/databases/{database}/tables/{table}/rows")
    Map<String, Integer> delete(@PathVariable String connectionId, @PathVariable String database, @PathVariable String table,
                                @RequestBody List<Map<String, Object>> keyRows) throws Exception {
        return Map.of("affectedRows", service.delete(connectionId, database, table, keyRows));
    }

    @PutMapping("/databases/{database}/tables/{table}/rows/batch")
    Map<String, Integer> batchUpdate(@PathVariable String connectionId, @PathVariable String database, @PathVariable String table,
                                     @RequestBody DatabaseService.BatchMutation mutation) throws Exception {
        return Map.of("affectedRows", service.batchUpdate(connectionId, database, table, mutation));
    }

    @PostMapping("/query")
    DatabaseService.QueryResult query(@PathVariable String connectionId, @RequestBody DatabaseService.QueryRequest request) throws Exception {
        return service.execute(connectionId, request.database(), request.sql(), Boolean.TRUE.equals(request.confirmed()));
    }

    @PostMapping("/query/risk")
    Map<String, Object> queryRisk(@RequestBody DatabaseService.QueryRequest request) {
        String reason = service.dangerReason(request.sql());
        return reason == null ? Map.of("dangerous", false) : Map.of("dangerous", true, "reason", reason);
    }

    @GetMapping("/databases/{database}/tables/{table}/export/csv")
    ResponseEntity<byte[]> csv(@PathVariable String connectionId, @PathVariable String database, @PathVariable String table) throws Exception {
        byte[] content = ("\uFEFF" + service.csv(connectionId, database, table)).getBytes(StandardCharsets.UTF_8);
        return download(table + ".csv", "text/csv;charset=UTF-8", content);
    }

    @GetMapping("/databases/{database}/tables/{table}/export/structure")
    ResponseEntity<byte[]> structure(@PathVariable String connectionId, @PathVariable String database, @PathVariable String table) throws Exception {
        return download(table + "-structure.sql", "application/sql;charset=UTF-8",
                service.createTableSql(connectionId, database, table).getBytes(StandardCharsets.UTF_8));
    }

    @GetMapping("/databases/{database}/tables/{table}/export/sql")
    ResponseEntity<byte[]> sql(@PathVariable String connectionId, @PathVariable String database, @PathVariable String table) throws Exception {
        return download(table + ".sql", "application/sql;charset=UTF-8",
                service.sqlDump(connectionId, database, table).getBytes(StandardCharsets.UTF_8));
    }

    @PostMapping("/databases/{database}/export/insert-sql")
    ResponseEntity<byte[]> batchInsertSql(@PathVariable String connectionId, @PathVariable String database,
                                          @RequestBody DatabaseService.BatchExportRequest request) throws Exception {
        return download(database + "-data.sql", "application/sql;charset=UTF-8",
                service.batchInsertSql(connectionId, database, request.tables()).getBytes(StandardCharsets.UTF_8));
    }

    @PostMapping("/databases/{database}/export/structure-sql")
    ResponseEntity<byte[]> batchStructureSql(@PathVariable String connectionId, @PathVariable String database,
                                             @RequestBody DatabaseService.BatchExportRequest request) throws Exception {
        return download(database + "-structure.sql", "application/sql;charset=UTF-8",
                service.batchStructureSql(connectionId, database, request.tables()).getBytes(StandardCharsets.UTF_8));
    }

    @PostMapping("/databases/{database}/export/full-sql")
    ResponseEntity<byte[]> batchFullSql(@PathVariable String connectionId, @PathVariable String database,
                                        @RequestBody DatabaseService.BatchExportRequest request) throws Exception {
        return download(database + "-structure-data.sql", "application/sql;charset=UTF-8",
                service.batchFullSql(connectionId, database, request.tables()).getBytes(StandardCharsets.UTF_8));
    }

    @PostMapping("/databases/{database}/export/data/{format}")
    ResponseEntity<byte[]> exportData(@PathVariable String connectionId, @PathVariable String database,
                                      @PathVariable String format, @RequestBody DatabaseService.BatchExportRequest request) throws Exception {
        DataTransferService.ExportResult result = transferService.export(connectionId, database, request.tables(), format);
        return download(result.filename(), "application/zip", result.content());
    }

    @PostMapping(value = "/databases/{database}/tables/{table}/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    DataTransferService.ImportResult importData(@PathVariable String connectionId, @PathVariable String database,
                                                @PathVariable String table, @RequestPart("file") MultipartFile file) throws Exception {
        return transferService.importFile(connectionId, database, table, file);
    }

    private ResponseEntity<byte[]> download(String filename, String contentType, byte[] content) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename.replace("\"", "") + "\"")
                .contentType(MediaType.parseMediaType(contentType))
                .body(content);
    }
}
