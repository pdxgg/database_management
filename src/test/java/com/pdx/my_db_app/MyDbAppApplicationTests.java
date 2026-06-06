package com.pdx.my_db_app;

import com.pdx.my_db_app.connection.ConnectionProfile;
import com.pdx.my_db_app.connection.ConnectionService;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = "app.config-dir=${java.io.tmpdir}/my-db-app-test")
class MyDbAppApplicationTests {
    @Autowired
    private ConnectionService connectionService;

    @Test
    void contextLoads() {
    }

    @Test
    void persistsConnectionWithoutExposingPassword() {
        ConnectionProfile saved = connectionService.save(new ConnectionProfile(
                null, "test-profile", "127.0.0.1", 3306, "root", "secret", null));

        Assertions.assertNull(saved.password());
        Assertions.assertTrue(connectionService.list().stream()
                .anyMatch(profile -> profile.id().equals(saved.id()) && profile.password() == null));

        connectionService.delete(saved.id());
    }
}
