package com.pdx.my_db_app.connection;

import org.springframework.stereotype.Service;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

@Service
public class ConnectionService {
    private final ConnectionRepository repository;

    public ConnectionService(ConnectionRepository repository) {
        this.repository = repository;
    }

    public java.util.List<ConnectionProfile> list() {
        return repository.list().stream().map(ConnectionProfile::publicView).toList();
    }

    public ConnectionProfile save(ConnectionProfile profile) {
        return repository.save(profile).publicView();
    }

    public void delete(String id) {
        repository.delete(id);
    }

    public String configLocation() {
        return repository.configDirectory().toString();
    }

    public String test(ConnectionProfile profile) throws SQLException {
        try (Connection connection = open(profile, profile.defaultDatabase())) {
            return connection.getMetaData().getDatabaseProductVersion();
        }
    }

    public String test(String id) throws SQLException {
        try (Connection connection = open(id, null)) {
            return connection.getMetaData().getDatabaseProductVersion();
        }
    }

    public Connection open(String id, String database) throws SQLException {
        return open(repository.get(id), database);
    }

    public Connection open(ConnectionProfile profile, String database) throws SQLException {
        String selectedDatabase = database == null || database.isBlank() ? profile.defaultDatabase() : database;
        String suffix = selectedDatabase == null ? "" : "/" + selectedDatabase.replace("`", "");
        String url = "jdbc:mysql://" + profile.host() + ":" + profile.port() + suffix
                + "?useUnicode=true&characterEncoding=utf8&serverTimezone=UTC&allowMultiQueries=false&useSSL=false";
        Properties properties = new Properties();
        properties.setProperty("user", profile.username());
        properties.setProperty("password", profile.password() == null ? "" : profile.password());
        properties.setProperty("connectTimeout", "5000");
        properties.setProperty("socketTimeout", "30000");
        return DriverManager.getConnection(url, properties);
    }
}
