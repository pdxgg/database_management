package com.pdx.my_db_app.backup;

import com.pdx.my_db_app.connection.ConnectionService;
import org.springframework.stereotype.Repository;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.sql.*;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

@Repository
public class BackupRepository {
    private static final Set<String> SYSTEM_DATABASES = Set.of("information_schema", "mysql", "performance_schema", "sys");
    private final ConnectionService connections;

    public BackupRepository(ConnectionService connections) {
        this.connections = connections;
    }

    public BackupSummary backup(String connectionId, Writer writer) throws SQLException, IOException {
        List<String> databases = businessDatabases(connectionId);
        long tables = 0;
        long rows = 0;
        writer.write("-- My DB App connection backup\nSET NAMES utf8mb4;\nSET FOREIGN_KEY_CHECKS=0;\n\n");
        for (String database : databases) {
            writer.write("-- Database: " + database + "\nCREATE DATABASE IF NOT EXISTS " + quote(database) + ";\nUSE " + quote(database) + ";\n\n");
            try (Connection connection = connections.open(connectionId, database)) {
                List<String> tableNames = objectNames(connection, database, "TABLE");
                List<String> viewNames = objectNames(connection, database, "VIEW");
                for (String table : tableNames) {
                    writer.write("-- Structure for " + table + "\nDROP TABLE IF EXISTS " + quote(table) + ";\n");
                    writer.write(showCreate(connection, "TABLE", table) + ";\n\n");
                    tables++;
                }
                for (String table : tableNames) {
                    writer.write("-- Data for " + table + "\n");
                    rows += writeData(connection, table, writer);
                    writer.write("\n");
                }
                for (String view : viewNames) {
                    writer.write("-- View " + view + "\nDROP VIEW IF EXISTS " + quote(view) + ";\n");
                    writer.write(showCreate(connection, "VIEW", view) + ";\n\n");
                }
            }
            writer.flush();
        }
        writer.write("SET FOREIGN_KEY_CHECKS=1;\n");
        writer.flush();
        return new BackupSummary(databases.size(), tables, rows);
    }

    public RestoreSummary restore(String connectionId, Reader reader) throws SQLException, IOException {
        int executed = 0;
        try (Connection connection = connections.open(connectionId, null);
             Statement statement = connection.createStatement()) {
            for (String sql : splitStatements(reader)) {
                if (!sql.isBlank()) {
                    statement.execute(sql);
                    executed++;
                }
            }
        }
        return new RestoreSummary(executed);
    }

    private List<String> businessDatabases(String connectionId) throws SQLException {
        List<String> databases = new ArrayList<>();
        try (Connection connection = connections.open(connectionId, null);
             ResultSet result = connection.getMetaData().getCatalogs()) {
            while (result.next()) {
                String database = result.getString(1);
                if (!SYSTEM_DATABASES.contains(database.toLowerCase())) databases.add(database);
            }
        }
        return databases;
    }

    private List<String> objectNames(Connection connection, String database, String type) throws SQLException {
        List<String> names = new ArrayList<>();
        try (ResultSet result = connection.getMetaData().getTables(database, null, "%", new String[]{type})) {
            while (result.next()) names.add(result.getString("TABLE_NAME"));
        }
        return names;
    }

    private String showCreate(Connection connection, String type, String name) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SHOW CREATE " + type + " " + quote(name))) {
            result.next();
            return result.getString(2);
        }
    }

    private long writeData(Connection connection, String table, Writer writer) throws SQLException, IOException {
        long count = 0;
        try (Statement statement = connection.createStatement(ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)) {
            statement.setFetchSize(Integer.MIN_VALUE);
            try (ResultSet result = statement.executeQuery("SELECT * FROM " + quote(table))) {
                ResultSetMetaData meta = result.getMetaData();
                while (result.next()) {
                    writer.write("INSERT INTO " + quote(table) + " (");
                    for (int i = 1; i <= meta.getColumnCount(); i++) {
                        if (i > 1) writer.write(',');
                        writer.write(quote(meta.getColumnLabel(i)));
                    }
                    writer.write(") VALUES (");
                    for (int i = 1; i <= meta.getColumnCount(); i++) {
                        if (i > 1) writer.write(',');
                        writer.write(sqlValue(result.getObject(i)));
                    }
                    writer.write(");\n");
                    count++;
                }
            }
        }
        return count;
    }

    private List<String> splitStatements(Reader source) throws IOException {
        StringBuilder current = new StringBuilder();
        List<String> statements = new ArrayList<>();
        boolean singleQuote = false;
        boolean doubleQuote = false;
        boolean backtick = false;
        boolean escaped = false;
        boolean lineComment = false;
        boolean blockComment = false;
        int previous = -1;
        try (BufferedReader reader = new BufferedReader(source)) {
            int value;
            while ((value = reader.read()) != -1) {
                char ch = (char) value;
                if (lineComment) {
                    if (ch == '\n') lineComment = false;
                    previous = value;
                    continue;
                }
                if (blockComment) {
                    if (previous == '*' && ch == '/') blockComment = false;
                    previous = value;
                    continue;
                }
                if (!singleQuote && !doubleQuote && !backtick && previous == '-' && ch == '-') {
                    if (!current.isEmpty()) current.setLength(current.length() - 1);
                    lineComment = true;
                    previous = value;
                    continue;
                }
                if (!singleQuote && !doubleQuote && !backtick && previous == '/' && ch == '*') {
                    if (!current.isEmpty()) current.setLength(current.length() - 1);
                    blockComment = true;
                    previous = value;
                    continue;
                }
                if (escaped) {
                    current.append(ch);
                    escaped = false;
                    previous = value;
                    continue;
                }
                if (ch == '\\' && (singleQuote || doubleQuote)) {
                    current.append(ch);
                    escaped = true;
                    previous = value;
                    continue;
                }
                if (ch == '\'' && !doubleQuote && !backtick) singleQuote = !singleQuote;
                else if (ch == '"' && !singleQuote && !backtick) doubleQuote = !doubleQuote;
                else if (ch == '`' && !singleQuote && !doubleQuote) backtick = !backtick;
                if (ch == ';' && !singleQuote && !doubleQuote && !backtick) {
                    if (!current.toString().isBlank()) statements.add(current.toString().trim());
                    current.setLength(0);
                } else {
                    current.append(ch);
                }
                previous = value;
            }
        }
        if (!current.toString().isBlank()) statements.add(current.toString().trim());
        return statements;
    }

    private String quote(String identifier) {
        return "`" + identifier.replace("`", "``") + "`";
    }

    private String sqlValue(Object value) {
        if (value == null) return "NULL";
        if (value instanceof Number || value instanceof Boolean) return String.valueOf(value);
        if (value instanceof byte[] bytes) return "X'" + HexFormat.of().formatHex(bytes) + "'";
        return "'" + String.valueOf(value).replace("\\", "\\\\").replace("'", "''")
                .replace("\r", "\\r").replace("\n", "\\n") + "'";
    }

    public record BackupSummary(long databases, long tables, long rows) {}
    public record RestoreSummary(long executedStatements) {}
}
