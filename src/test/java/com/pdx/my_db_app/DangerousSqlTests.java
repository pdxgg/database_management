package com.pdx.my_db_app;

import com.pdx.my_db_app.database.DatabaseRepository;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DangerousSqlTests {
    private final DatabaseRepository repository = new DatabaseRepository(null, 500, 30);

    @Test
    void detectsGlobalUpdateAndDelete() {
        assertNotNull(repository.dangerReason("UPDATE users SET status = 0"));
        assertNotNull(repository.dangerReason("DELETE FROM users WHERE 1=1"));
        assertNotNull(repository.dangerReason("TRUNCATE TABLE users"));
        assertNull(repository.dangerReason("UPDATE users SET status = 0 WHERE id = 1"));
        assertNull(repository.dangerReason("DELETE FROM users WHERE id = 1"));
        assertNull(repository.dangerReason("SELECT * FROM users"));
    }
}
