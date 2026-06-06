package com.pdx.my_db_app.generator;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/connections/{connectionId}/databases/{database}/code-generation")
public class CodeGeneratorController {
    private final CodeGeneratorService service;

    public CodeGeneratorController(CodeGeneratorService service) {
        this.service = service;
    }

    @PostMapping
    ResponseEntity<byte[]> generate(@PathVariable String connectionId, @PathVariable String database,
                                    @RequestBody CodeGeneratorService.GenerateRequest request) throws Exception {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + database.replace("\"", "") + "-crud-code.zip\"")
                .contentType(MediaType.parseMediaType("application/zip"))
                .body(service.generate(connectionId, database, request));
    }
}
