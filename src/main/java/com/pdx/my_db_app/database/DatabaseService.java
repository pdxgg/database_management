package com.pdx.my_db_app.database;

import org.springframework.stereotype.Service;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;

@Service
public class DatabaseService {
    private final DatabaseRepository repository;

    public DatabaseService(DatabaseRepository repository) {
        this.repository = repository;
    }

    public List<String> databases(String connectionId) throws SQLException {
        return repository.databases(connectionId);
    }

    public List<Map<String, Object>> tables(String connectionId, String database) throws SQLException {
        return repository.tables(connectionId, database);
    }

    public List<Map<String, Object>> columns(String connectionId, String database, String table) throws SQLException {
        return repository.columns(connectionId, database, table);
    }

    public Map<String, Object> rows(String connectionId, String database, String table, int page, int size,
                                    String sort, String direction, String search) throws SQLException {
        return repository.rows(connectionId, database, table, page, size, sort, direction, search);
    }

    public int insert(String connectionId, String database, String table, Map<String, Object> values) throws SQLException {
        return repository.insert(connectionId, database, table, values);
    }

    public int update(String connectionId, String database, String table, Mutation mutation) throws SQLException {
        return repository.update(connectionId, database, table,
                new DatabaseRepository.Mutation(mutation.keys(), mutation.values()));
    }

    public int delete(String connectionId, String database, String table, List<Map<String, Object>> keyRows) throws SQLException {
        return repository.delete(connectionId, database, table, keyRows);
    }

    public int batchUpdate(String connectionId, String database, String table, BatchMutation mutation) throws SQLException {
        return repository.batchUpdate(connectionId, database, table,
                new DatabaseRepository.BatchMutation(mutation.keyRows(), mutation.values()));
    }

    public QueryResult execute(String connectionId, String database, String sql, boolean confirmed) throws SQLException {
        DatabaseRepository.QueryResult result = repository.execute(connectionId, database, sql, confirmed);
        ExplainResult explain = result.explain() == null ? null
                : new ExplainResult(result.explain().columns(), result.explain().rows(), result.explain().error());
        return new QueryResult(result.columns(), result.rows(), result.affectedRows(), result.rowCount(), result.elapsedMs(), explain);
    }

    public String dangerReason(String sql) {
        return repository.dangerReason(sql);
    }

    public String createTableSql(String connectionId, String database, String table) throws SQLException {
        return repository.createTableSql(connectionId, database, table);
    }

    public String csv(String connectionId, String database, String table) throws SQLException {
        return repository.csv(connectionId, database, table);
    }

    public String sqlDump(String connectionId, String database, String table) throws SQLException {
        return repository.sqlDump(connectionId, database, table);
    }

    public String batchInsertSql(String connectionId, String database, List<String> tables) throws SQLException {
        return repository.batchInsertSql(connectionId, database, tables);
    }

    public String batchStructureSql(String connectionId, String database, List<String> tables) throws SQLException {
        return repository.batchStructureSql(connectionId, database, tables);
    }

    public String batchFullSql(String connectionId, String database, List<String> tables) throws SQLException {
        return repository.batchFullSql(connectionId, database, tables);
    }

    public record Mutation(Map<String, Object> keys, Map<String, Object> values) {}
    public record BatchMutation(List<Map<String, Object>> keyRows, Map<String, Object> values) {}
    public record QueryRequest(String database, String sql, Boolean confirmed) {}
    public record ExplainResult(List<String> columns, List<Map<String, Object>> rows, String error) {}
    public record QueryResult(List<String> columns, List<Map<String, Object>> rows, int affectedRows, int rowCount,
                              long elapsedMs, ExplainResult explain) {}
    public record BatchExportRequest(List<String> tables) {}
}
