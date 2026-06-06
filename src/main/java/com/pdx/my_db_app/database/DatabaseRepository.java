package com.pdx.my_db_app.database;

import com.pdx.my_db_app.connection.ConnectionService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

import java.sql.*;
import java.util.*;

@Repository
public class DatabaseRepository {
    private final ConnectionService connections;
    private final int maxRows;
    private final int timeoutSeconds;

    public DatabaseRepository(ConnectionService connections,
                           @Value("${app.query.max-rows:500}") int maxRows,
                           @Value("${app.query.timeout-seconds:30}") int timeoutSeconds) {
        this.connections = connections;
        this.maxRows = maxRows;
        this.timeoutSeconds = timeoutSeconds;
    }

    public List<String> databases(String connectionId) throws SQLException {
        try (Connection connection = connections.open(connectionId, null);
             ResultSet result = connection.getMetaData().getCatalogs()) {
            List<String> databases = new ArrayList<>();
            while (result.next()) databases.add(result.getString(1));
            return databases;
        }
    }

    public List<Map<String, Object>> tables(String connectionId, String database) throws SQLException {
        try (Connection connection = connections.open(connectionId, database);
             ResultSet result = connection.getMetaData().getTables(database, null, "%", new String[]{"TABLE", "VIEW"})) {
            List<Map<String, Object>> tables = new ArrayList<>();
            while (result.next()) {
                tables.add(Map.of("name", result.getString("TABLE_NAME"), "type", result.getString("TABLE_TYPE")));
            }
            return tables;
        }
    }

    public List<Map<String, Object>> columns(String connectionId, String database, String table) throws SQLException {
        try (Connection connection = connections.open(connectionId, database)) {
            Set<String> primaryKeys = primaryKeys(connection, database, table);
            try (ResultSet result = connection.getMetaData().getColumns(database, null, table, "%")) {
                List<Map<String, Object>> columns = new ArrayList<>();
                while (result.next()) {
                    Map<String, Object> column = new LinkedHashMap<>();
                    String name = result.getString("COLUMN_NAME");
                    column.put("name", name);
                    column.put("type", result.getString("TYPE_NAME"));
                    column.put("size", result.getInt("COLUMN_SIZE"));
                    column.put("nullable", result.getInt("NULLABLE") != DatabaseMetaData.columnNoNulls);
                    column.put("defaultValue", result.getString("COLUMN_DEF"));
                    column.put("autoIncrement", "YES".equals(result.getString("IS_AUTOINCREMENT")));
                    column.put("primaryKey", primaryKeys.contains(name));
                    columns.add(column);
                }
                return columns;
            }
        }
    }

    public Map<String, Object> rows(String connectionId, String database, String table, int page, int size,
                                    String sort, String direction, String search) throws SQLException {
        int pageSize = Math.max(1, Math.min(size, maxRows));
        int offset = Math.max(0, page - 1) * pageSize;
        try (Connection connection = connections.open(connectionId, database)) {
            assertTable(connection, database, table);
            List<String> names = columnNames(connection, database, table);
            StringBuilder where = new StringBuilder();
            List<Object> parameters = new ArrayList<>();
            if (search != null && !search.isBlank() && !names.isEmpty()) {
                where.append(" WHERE ");
                for (int i = 0; i < names.size(); i++) {
                    if (i > 0) where.append(" OR ");
                    where.append("CAST(").append(quote(names.get(i))).append(" AS CHAR) LIKE ?");
                    parameters.add("%" + search + "%");
                }
            }
            String order = "";
            if (sort != null && names.contains(sort)) {
                order = " ORDER BY " + quote(sort) + ("desc".equalsIgnoreCase(direction) ? " DESC" : " ASC");
            }
            long total;
            try (PreparedStatement count = connection.prepareStatement("SELECT COUNT(*) FROM " + quote(table) + where)) {
                bind(count, parameters);
                try (ResultSet result = count.executeQuery()) {
                    result.next();
                    total = result.getLong(1);
                }
            }
            String sql = "SELECT * FROM " + quote(table) + where + order + " LIMIT ? OFFSET ?";
            parameters.add(pageSize);
            parameters.add(offset);
            List<Map<String, Object>> data;
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setQueryTimeout(timeoutSeconds);
                bind(statement, parameters);
                data = readRows(statement.executeQuery());
            }
            return Map.of("columns", names, "primaryKeys", primaryKeys(connection, database, table),
                    "rows", data, "total", total, "page", Math.max(1, page), "size", pageSize);
        }
    }

    public int insert(String connectionId, String database, String table, Map<String, Object> values) throws SQLException {
        if (values == null || values.isEmpty()) throw new IllegalArgumentException("新增数据不能为空");
        try (Connection connection = connections.open(connectionId, database)) {
            List<String> columns = columnNames(connection, database, table);
            assertColumns(columns, values.keySet());
            List<String> keys = new ArrayList<>(values.keySet());
            String sql = "INSERT INTO " + quote(table) + " (" + keys.stream().map(this::quote).reduce((a, b) -> a + "," + b).orElse("") +
                    ") VALUES (" + String.join(",", Collections.nCopies(keys.size(), "?")) + ")";
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                bind(statement, keys.stream().map(values::get).toList());
                return statement.executeUpdate();
            }
        }
    }

    public int update(String connectionId, String database, String table, Mutation mutation) throws SQLException {
        if (mutation.values() == null || mutation.values().isEmpty()) throw new IllegalArgumentException("修改数据不能为空");
        try (Connection connection = connections.open(connectionId, database)) {
            Set<String> primaryKeys = requirePrimaryKeys(connection, database, table, mutation.keys());
            List<String> columns = columnNames(connection, database, table);
            assertColumns(columns, mutation.values().keySet());
            List<String> values = new ArrayList<>(mutation.values().keySet());
            String set = values.stream().map(key -> quote(key) + "=?").reduce((a, b) -> a + "," + b).orElse("");
            String where = primaryKeys.stream().map(key -> quote(key) + "=?").reduce((a, b) -> a + " AND " + b).orElseThrow();
            try (PreparedStatement statement = connection.prepareStatement("UPDATE " + quote(table) + " SET " + set + " WHERE " + where)) {
                List<Object> parameters = new ArrayList<>(values.stream().map(mutation.values()::get).toList());
                parameters.addAll(primaryKeys.stream().map(mutation.keys()::get).toList());
                bind(statement, parameters);
                return statement.executeUpdate();
            }
        }
    }

    public int delete(String connectionId, String database, String table, List<Map<String, Object>> keyRows) throws SQLException {
        if (keyRows == null || keyRows.isEmpty()) throw new IllegalArgumentException("请选择要删除的数据");
        try (Connection connection = connections.open(connectionId, database)) {
            connection.setAutoCommit(false);
            try {
                Set<String> primaryKeys = requirePrimaryKeys(connection, database, table, keyRows.getFirst());
                String where = primaryKeys.stream().map(key -> quote(key) + "=?").reduce((a, b) -> a + " AND " + b).orElseThrow();
                int affected = 0;
                try (PreparedStatement statement = connection.prepareStatement("DELETE FROM " + quote(table) + " WHERE " + where)) {
                    for (Map<String, Object> keys : keyRows) {
                        requirePrimaryKeys(connection, database, table, keys);
                        bind(statement, primaryKeys.stream().map(keys::get).toList());
                        affected += statement.executeUpdate();
                    }
                }
                connection.commit();
                return affected;
            } catch (Exception exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    public int batchUpdate(String connectionId, String database, String table, BatchMutation mutation) throws SQLException {
        if (mutation.keyRows() == null || mutation.keyRows().isEmpty()) throw new IllegalArgumentException("请选择要修改的数据");
        if (mutation.values() == null || mutation.values().isEmpty()) throw new IllegalArgumentException("修改数据不能为空");
        try (Connection connection = connections.open(connectionId, database)) {
            connection.setAutoCommit(false);
            try {
                Set<String> primaryKeys = requirePrimaryKeys(connection, database, table, mutation.keyRows().getFirst());
                assertColumns(columnNames(connection, database, table), mutation.values().keySet());
                List<String> values = new ArrayList<>(mutation.values().keySet());
                String set = values.stream().map(key -> quote(key) + "=?").reduce((a, b) -> a + "," + b).orElseThrow();
                String where = primaryKeys.stream().map(key -> quote(key) + "=?").reduce((a, b) -> a + " AND " + b).orElseThrow();
                int affected = 0;
                try (PreparedStatement statement = connection.prepareStatement("UPDATE " + quote(table) + " SET " + set + " WHERE " + where)) {
                    for (Map<String, Object> keys : mutation.keyRows()) {
                        requirePrimaryKeys(connection, database, table, keys);
                        List<Object> parameters = new ArrayList<>(values.stream().map(mutation.values()::get).toList());
                        parameters.addAll(primaryKeys.stream().map(keys::get).toList());
                        bind(statement, parameters);
                        affected += statement.executeUpdate();
                    }
                }
                connection.commit();
                return affected;
            } catch (Exception exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    public QueryResult execute(String connectionId, String database, String sql, boolean confirmed) throws SQLException {
        String normalized = sql == null ? "" : sql.trim();
        if (normalized.isBlank()) throw new IllegalArgumentException("SQL 不能为空");
        if (containsMultipleStatements(normalized)) throw new IllegalArgumentException("一次只能执行一条 SQL");
        String danger = dangerReason(normalized);
        if (danger != null && !confirmed) throw new IllegalArgumentException("危险 SQL 需要二次确认：" + danger);
        long start = System.currentTimeMillis();
        try (Connection connection = connections.open(connectionId, database);
             Statement statement = connection.createStatement()) {
            statement.setQueryTimeout(timeoutSeconds);
            statement.setMaxRows(maxRows);
            boolean hasResult = statement.execute(normalized);
            if (hasResult) {
                ResultSet resultSet = statement.getResultSet();
                List<String> columns = resultColumns(resultSet);
                List<Map<String, Object>> rows = readRows(resultSet);
                ExplainResult explain = explainable(normalized) ? explain(connection, normalized) : null;
                return new QueryResult(columns, rows, -1, rows.size(), System.currentTimeMillis() - start, explain);
            }
            return new QueryResult(List.of(), List.of(), statement.getUpdateCount(), 0, System.currentTimeMillis() - start, null);
        }
    }

    private ExplainResult explain(Connection connection, String sql) {
        try (Statement statement = connection.createStatement()) {
            statement.setQueryTimeout(timeoutSeconds);
            try (ResultSet result = statement.executeQuery("EXPLAIN " + sql)) {
                List<String> columns = resultColumns(result);
                return new ExplainResult(columns, readRows(result), null);
            }
        } catch (SQLException exception) {
            return new ExplainResult(List.of(), List.of(), exception.getMessage());
        }
    }

    private boolean explainable(String sql) {
        String keyword = sql.stripLeading().split("\\s+", 2)[0].toUpperCase(Locale.ROOT);
        return "SELECT".equals(keyword) || "WITH".equals(keyword);
    }

    public String dangerReason(String sql) {
        String normalized = sql.replaceAll("(?s)/\\*.*?\\*/", " ")
                .replaceAll("(?m)--.*$", " ").trim().toUpperCase(Locale.ROOT);
        boolean globalWhere = normalized.matches("(?s).*\\bWHERE\\s+(1\\s*=\\s*1|0\\s*=\\s*0|TRUE)\\s*;?\\s*$");
        if (normalized.matches("^UPDATE\\s+.*") && (!normalized.matches("(?s).*\\bWHERE\\b.*") || globalWhere)) {
            return "UPDATE 使用了空或全局 WHERE 条件，将修改整张表";
        }
        if (normalized.matches("^DELETE\\s+.*") && (!normalized.matches("(?s).*\\bWHERE\\b.*") || globalWhere)) {
            return "DELETE 使用了空或全局 WHERE 条件，将删除整张表数据";
        }
        if (normalized.matches("^(DROP|TRUNCATE)\\b.*")) return "该语句会删除数据库对象或清空全部数据";
        if (normalized.matches("^(ALTER|RENAME)\\b.*")) return "该语句会修改数据库结构";
        if (normalized.matches("^(GRANT|REVOKE|CREATE\\s+USER|ALTER\\s+USER|DROP\\s+USER)\\b.*")) return "该语句会修改数据库账户或权限";
        return null;
    }

    public String createTableSql(String connectionId, String database, String table) throws SQLException {
        try (Connection connection = connections.open(connectionId, database);
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SHOW CREATE TABLE " + quote(table))) {
            result.next();
            return result.getString(2) + ";";
        }
    }

    public String csv(String connectionId, String database, String table) throws SQLException {
        try (Connection connection = connections.open(connectionId, database);
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT * FROM " + quote(table))) {
            ResultSetMetaData meta = result.getMetaData();
            StringBuilder csv = new StringBuilder();
            for (int i = 1; i <= meta.getColumnCount(); i++) {
                if (i > 1) csv.append(',');
                csv.append(csvValue(meta.getColumnLabel(i)));
            }
            csv.append('\n');
            while (result.next()) {
                for (int i = 1; i <= meta.getColumnCount(); i++) {
                    if (i > 1) csv.append(',');
                    csv.append(csvValue(result.getObject(i)));
                }
                csv.append('\n');
            }
            return csv.toString();
        }
    }

    public String sqlDump(String connectionId, String database, String table) throws SQLException {
        StringBuilder dump = new StringBuilder();
        dump.append("DROP TABLE IF EXISTS ").append(quote(table)).append(";\n")
                .append(createTableSql(connectionId, database, table)).append("\n\n");
        try (Connection connection = connections.open(connectionId, database);
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT * FROM " + quote(table))) {
            ResultSetMetaData meta = result.getMetaData();
            while (result.next()) {
                dump.append("INSERT INTO ").append(quote(table)).append(" VALUES (");
                for (int i = 1; i <= meta.getColumnCount(); i++) {
                    if (i > 1) dump.append(',');
                    Object value = result.getObject(i);
                    if (value == null) dump.append("NULL");
                    else if (value instanceof Number || value instanceof Boolean) dump.append(value);
                    else dump.append('\'').append(String.valueOf(value).replace("\\", "\\\\").replace("'", "''")).append('\'');
                }
                dump.append(");\n");
            }
        }
        return dump.toString();
    }

    public String batchInsertSql(String connectionId, String database, List<String> tables) throws SQLException {
        List<String> selectedTables = validateExportTables(connectionId, database, tables);
        StringBuilder dump = exportHeader(database, "data");
        try (Connection connection = connections.open(connectionId, database)) {
            for (String table : selectedTables) {
                dump.append("\n-- Data for table ").append(quote(table)).append("\n");
                appendInsertStatements(connection, table, dump);
            }
        }
        dump.append("\nSET FOREIGN_KEY_CHECKS=1;\n");
        return dump.toString();
    }

    public String batchStructureSql(String connectionId, String database, List<String> tables) throws SQLException {
        List<String> selectedTables = validateExportTables(connectionId, database, tables);
        StringBuilder dump = exportHeader(database, "structure");
        for (String table : selectedTables) {
            dump.append("\n-- Structure for table ").append(quote(table)).append("\n")
                    .append("DROP TABLE IF EXISTS ").append(quote(table)).append(";\n")
                    .append(createTableSql(connectionId, database, table)).append("\n");
        }
        dump.append("\nSET FOREIGN_KEY_CHECKS=1;\n");
        return dump.toString();
    }

    public String batchFullSql(String connectionId, String database, List<String> tables) throws SQLException {
        List<String> selectedTables = validateExportTables(connectionId, database, tables);
        StringBuilder dump = exportHeader(database, "structure and data");
        for (String table : selectedTables) {
            dump.append("\n-- Structure for table ").append(quote(table)).append("\n")
                    .append("DROP TABLE IF EXISTS ").append(quote(table)).append(";\n")
                    .append(createTableSql(connectionId, database, table)).append("\n");
        }
        try (Connection connection = connections.open(connectionId, database)) {
            for (String table : selectedTables) {
                dump.append("\n-- Data for table ").append(quote(table)).append("\n");
                appendInsertStatements(connection, table, dump);
            }
        }
        dump.append("\nSET FOREIGN_KEY_CHECKS=1;\n");
        return dump.toString();
    }

    private List<String> validateExportTables(String connectionId, String database, List<String> requested) throws SQLException {
        if (requested == null || requested.isEmpty()) throw new IllegalArgumentException("请选择要导出的表");
        Set<String> available = new LinkedHashSet<>();
        for (Map<String, Object> table : tables(connectionId, database)) {
            if ("TABLE".equals(table.get("type"))) available.add(String.valueOf(table.get("name")));
        }
        if (!available.containsAll(requested)) throw new IllegalArgumentException("导出列表包含不存在的表或视图");
        return requested.stream().distinct().toList();
    }

    private StringBuilder exportHeader(String database, String mode) {
        return new StringBuilder("-- My DB App batch ").append(mode).append(" export\n")
                .append("-- Database: ").append(database).append("\n")
                .append("SET NAMES utf8mb4;\n")
                .append("SET FOREIGN_KEY_CHECKS=0;\n");
    }

    private void appendInsertStatements(Connection connection, String table, StringBuilder dump) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT * FROM " + quote(table))) {
            ResultSetMetaData meta = result.getMetaData();
            while (result.next()) {
                dump.append("INSERT INTO ").append(quote(table)).append(" (");
                for (int i = 1; i <= meta.getColumnCount(); i++) {
                    if (i > 1) dump.append(',');
                    dump.append(quote(meta.getColumnLabel(i)));
                }
                dump.append(") VALUES (");
                for (int i = 1; i <= meta.getColumnCount(); i++) {
                    if (i > 1) dump.append(',');
                    dump.append(sqlValue(result.getObject(i)));
                }
                dump.append(");\n");
            }
        }
    }

    private String sqlValue(Object value) {
        if (value == null) return "NULL";
        if (value instanceof Number || value instanceof Boolean) return String.valueOf(value);
        if (value instanceof byte[] bytes) return "X'" + java.util.HexFormat.of().formatHex(bytes) + "'";
        return "'" + String.valueOf(value).replace("\\", "\\\\").replace("'", "''")
                .replace("\r", "\\r").replace("\n", "\\n") + "'";
    }

    private Set<String> requirePrimaryKeys(Connection connection, String database, String table, Map<String, Object> keys) throws SQLException {
        Set<String> primaryKeys = primaryKeys(connection, database, table);
        if (primaryKeys.isEmpty()) throw new IllegalArgumentException("该表没有主键，不允许修改或删除");
        if (keys == null || !keys.keySet().containsAll(primaryKeys)) throw new IllegalArgumentException("主键数据不完整");
        return primaryKeys;
    }

    private Set<String> primaryKeys(Connection connection, String database, String table) throws SQLException {
        Set<String> keys = new LinkedHashSet<>();
        try (ResultSet result = connection.getMetaData().getPrimaryKeys(database, null, table)) {
            while (result.next()) keys.add(result.getString("COLUMN_NAME"));
        }
        return keys;
    }

    private List<String> columnNames(Connection connection, String database, String table) throws SQLException {
        assertTable(connection, database, table);
        List<String> names = new ArrayList<>();
        try (ResultSet result = connection.getMetaData().getColumns(database, null, table, "%")) {
            while (result.next()) names.add(result.getString("COLUMN_NAME"));
        }
        return names;
    }

    private void assertTable(Connection connection, String database, String table) throws SQLException {
        try (ResultSet result = connection.getMetaData().getTables(database, null, table, new String[]{"TABLE", "VIEW"})) {
            if (!result.next()) throw new IllegalArgumentException("表或视图不存在");
        }
    }

    private void assertColumns(List<String> columns, Set<String> requested) {
        if (!columns.containsAll(requested)) throw new IllegalArgumentException("包含无效字段");
    }

    private String quote(String identifier) {
        if (identifier == null || identifier.isBlank() || identifier.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("无效数据库标识符");
        }
        return "`" + identifier.replace("`", "``") + "`";
    }

    private void bind(PreparedStatement statement, List<?> parameters) throws SQLException {
        for (int i = 0; i < parameters.size(); i++) statement.setObject(i + 1, parameters.get(i));
    }

    private List<Map<String, Object>> readRows(ResultSet result) throws SQLException {
        ResultSetMetaData meta = result.getMetaData();
        List<Map<String, Object>> rows = new ArrayList<>();
        while (result.next()) {
            Map<String, Object> row = new LinkedHashMap<>();
            for (int i = 1; i <= meta.getColumnCount(); i++) row.put(meta.getColumnLabel(i), result.getObject(i));
            rows.add(row);
        }
        return rows;
    }

    private List<String> resultColumns(ResultSet result) throws SQLException {
        List<String> columns = new ArrayList<>();
        ResultSetMetaData meta = result.getMetaData();
        for (int i = 1; i <= meta.getColumnCount(); i++) columns.add(meta.getColumnLabel(i));
        return columns;
    }

    private boolean containsMultipleStatements(String sql) {
        String withoutTrailing = sql.endsWith(";") ? sql.substring(0, sql.length() - 1) : sql;
        return withoutTrailing.contains(";");
    }

    private String csvValue(Object value) {
        if (value == null) return "";
        return "\"" + String.valueOf(value).replace("\"", "\"\"") + "\"";
    }

    public record Mutation(Map<String, Object> keys, Map<String, Object> values) {}
    public record BatchMutation(List<Map<String, Object>> keyRows, Map<String, Object> values) {}
    public record QueryRequest(String database, String sql) {}
    public record ExplainResult(List<String> columns, List<Map<String, Object>> rows, String error) {}
    public record QueryResult(List<String> columns, List<Map<String, Object>> rows, int affectedRows, int rowCount,
                              long elapsedMs, ExplainResult explain) {}
}
