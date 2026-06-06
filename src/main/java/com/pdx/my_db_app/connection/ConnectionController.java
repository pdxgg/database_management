package com.pdx.my_db_app.connection;

import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/connections")
public class ConnectionController {
    private final ConnectionService connectionService;

    public ConnectionController(ConnectionService connectionService) {
        this.connectionService = connectionService;
    }

    @GetMapping
    List<ConnectionProfile> list() {
        return connectionService.list();
    }

    @GetMapping("/config-location")
    Map<String, String> configLocation() {
        return Map.of("path", connectionService.configLocation());
    }

    @PostMapping
    ConnectionProfile save(@RequestBody ConnectionProfile profile) {
        return connectionService.save(profile);
    }

    @DeleteMapping("/{id}")
    void delete(@PathVariable String id) {
        connectionService.delete(id);
    }

    @PostMapping("/test")
    Map<String, Object> test(@RequestBody ConnectionProfile profile) throws Exception {
        return Map.of("success", true, "version", connectionService.test(profile));
    }

    @PostMapping("/{id}/test")
    Map<String, Object> testSaved(@PathVariable String id) throws Exception {
        return Map.of("success", true, "version", connectionService.test(id));
    }
}
