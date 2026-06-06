package com.pdx.my_db_app.connection;

public record ConnectionProfile(
        String id,
        String name,
        String host,
        int port,
        String username,
        String password,
        String defaultDatabase
) {
    public ConnectionProfile publicView() {
        return new ConnectionProfile(id, name, host, port, username, null, defaultDatabase);
    }
}
