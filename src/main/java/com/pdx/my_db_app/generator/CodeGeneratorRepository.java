package com.pdx.my_db_app.generator;

import com.pdx.my_db_app.connection.ConnectionService;
import org.springframework.stereotype.Repository;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Repository
public class CodeGeneratorRepository {
    private final ConnectionService connections;

    public CodeGeneratorRepository(ConnectionService connections) {
        this.connections = connections;
    }

    public List<TableMeta> loadTables(String connectionId, String database, List<String> tableNames) throws SQLException {
        if (tableNames == null || tableNames.isEmpty()) throw new IllegalArgumentException("请选择要生成代码的数据表");
        try (Connection connection = connections.open(connectionId, database)) {
            DatabaseMetaData metaData = connection.getMetaData();
            List<TableMeta> tables = new ArrayList<>();
            for (String tableName : tableNames.stream().distinct().toList()) {
                assertTable(metaData, database, tableName);
                Set<String> primaryKeys = new LinkedHashSet<>();
                try (ResultSet keys = metaData.getPrimaryKeys(database, null, tableName)) {
                    while (keys.next()) primaryKeys.add(keys.getString("COLUMN_NAME"));
                }
                if (primaryKeys.size() != 1) {
                    throw new IllegalArgumentException("表 " + tableName + " 必须包含且只能包含一个主键才能生成 CRUD 代码");
                }
                List<ColumnMeta> columns = new ArrayList<>();
                try (ResultSet result = metaData.getColumns(database, null, tableName, "%")) {
                    while (result.next()) {
                        String name = result.getString("COLUMN_NAME");
                        columns.add(new ColumnMeta(name, result.getString("TYPE_NAME"), result.getInt("DATA_TYPE"),
                                result.getInt("COLUMN_SIZE"), result.getInt("NULLABLE") != DatabaseMetaData.columnNoNulls,
                                "YES".equals(result.getString("IS_AUTOINCREMENT")), primaryKeys.contains(name),
                                result.getString("REMARKS")));
                    }
                }
                tables.add(new TableMeta(tableName, primaryKeys.iterator().next(), columns));
            }
            return tables;
        }
    }

    private void assertTable(DatabaseMetaData metaData, String database, String table) throws SQLException {
        try (ResultSet result = metaData.getTables(database, null, table, new String[]{"TABLE"})) {
            if (!result.next()) throw new IllegalArgumentException("表不存在或不是普通数据表：" + table);
        }
    }

    public record TableMeta(String tableName, String primaryKey, List<ColumnMeta> columns) {}
    public record ColumnMeta(String name, String dbType, int jdbcType, int size, boolean nullable,
                             boolean autoIncrement, boolean primaryKey, String comment) {}
}
