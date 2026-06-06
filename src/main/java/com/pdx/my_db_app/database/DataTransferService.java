package com.pdx.my_db_app.database;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pdx.my_db_app.connection.ConnectionService;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVPrinter;
import org.apache.commons.csv.CSVRecord;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@Service
public class DataTransferService {
    private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd-HH-mm");
    private final ConnectionService connections;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public DataTransferService(ConnectionService connections) {
        this.connections = connections;
    }

    public ExportResult export(String connectionId, String database, List<String> tables, String format) throws Exception {
        if (!Set.of("csv", "excel", "json").contains(format)) throw new IllegalArgumentException("不支持的导出格式");
        if (tables == null || tables.isEmpty()) throw new IllegalArgumentException("请选择要导出的表");
        String stamp = LocalDateTime.now().format(FILE_TIME);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(output, StandardCharsets.UTF_8);
             Connection connection = connections.open(connectionId, database)) {
            for (String table : tables.stream().distinct().toList()) {
                assertTable(connection, database, table);
                byte[] content = switch (format) {
                    case "csv" -> csv(connection, table);
                    case "excel" -> excel(connection, table);
                    default -> json(connection, table);
                };
                String extension = "excel".equals(format) ? "xlsx" : format;
                zip.putNextEntry(new ZipEntry(format + "-" + safeName(table) + "-" + stamp + "." + extension));
                zip.write(content);
                zip.closeEntry();
            }
        }
        return new ExportResult(format + "-" + safeName(database) + "-" + stamp + ".zip", output.toByteArray());
    }

    public ImportResult importFile(String connectionId, String database, String table, MultipartFile file) throws Exception {
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("请选择导入文件");
        String filename = Optional.ofNullable(file.getOriginalFilename()).orElse("").toLowerCase(Locale.ROOT);
        List<Map<String, Object>> rows;
        if (filename.endsWith(".csv")) rows = parseCsv(file);
        else if (filename.endsWith(".xlsx")) rows = parseExcel(file);
        else if (filename.endsWith(".json")) rows = parseJson(file);
        else throw new IllegalArgumentException("仅支持 CSV、XLSX、JSON 文件");
        if (rows.isEmpty()) return new ImportResult(0);
        try (Connection connection = connections.open(connectionId, database)) {
            assertTable(connection, database, table);
            List<String> available = columns(connection, database, table);
            List<String> selected = new ArrayList<>(rows.getFirst().keySet());
            if (!available.containsAll(selected)) throw new IllegalArgumentException("导入文件包含目标表不存在的字段");
            String sql = "INSERT INTO `" + table.replace("`", "``") + "` (" +
                    selected.stream().map(name -> "`" + name.replace("`", "``") + "`").reduce((a, b) -> a + "," + b).orElseThrow() +
                    ") VALUES (" + String.join(",", Collections.nCopies(selected.size(), "?")) + ")";
            connection.setAutoCommit(false);
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                for (Map<String, Object> row : rows) {
                    for (int i = 0; i < selected.size(); i++) statement.setObject(i + 1, row.get(selected.get(i)));
                    statement.addBatch();
                }
                int inserted = Arrays.stream(statement.executeBatch()).map(value -> value == Statement.SUCCESS_NO_INFO ? 1 : Math.max(value, 0)).sum();
                connection.commit();
                return new ImportResult(inserted);
            } catch (Exception exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    private byte[] csv(Connection connection, String table) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        output.write("\uFEFF".getBytes(StandardCharsets.UTF_8));
        try (Writer writer = new OutputStreamWriter(output, StandardCharsets.UTF_8);
             CSVPrinter printer = new CSVPrinter(writer, CSVFormat.DEFAULT);
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT * FROM `" + table.replace("`", "``") + "`")) {
            ResultSetMetaData meta = result.getMetaData();
            List<String> headers = new ArrayList<>();
            for (int i = 1; i <= meta.getColumnCount(); i++) headers.add(meta.getColumnLabel(i));
            printer.printRecord(headers);
            while (result.next()) {
                List<Object> row = new ArrayList<>();
                for (int i = 1; i <= meta.getColumnCount(); i++) row.add(result.getObject(i));
                printer.printRecord(row);
            }
        }
        return output.toByteArray();
    }

    private byte[] excel(Connection connection, String table) throws Exception {
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream();
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT * FROM `" + table.replace("`", "``") + "`")) {
            Sheet sheet = workbook.createSheet(safeName(table).substring(0, Math.min(31, safeName(table).length())));
            CellStyle headerStyle = workbook.createCellStyle();
            Font font = workbook.createFont();
            font.setBold(true);
            headerStyle.setFont(font);
            headerStyle.setFillForegroundColor(IndexedColors.LIGHT_CORNFLOWER_BLUE.getIndex());
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            ResultSetMetaData meta = result.getMetaData();
            Row header = sheet.createRow(0);
            for (int i = 1; i <= meta.getColumnCount(); i++) {
                Cell cell = header.createCell(i - 1);
                cell.setCellValue(meta.getColumnLabel(i));
                cell.setCellStyle(headerStyle);
            }
            int rowIndex = 1;
            while (result.next()) {
                Row row = sheet.createRow(rowIndex++);
                for (int i = 1; i <= meta.getColumnCount(); i++) writeCell(row.createCell(i - 1), result.getObject(i));
            }
            sheet.createFreezePane(0, 1);
            sheet.setAutoFilter(new org.apache.poi.ss.util.CellRangeAddress(0, Math.max(0, rowIndex - 1), 0, meta.getColumnCount() - 1));
            for (int i = 0; i < meta.getColumnCount(); i++) {
                sheet.autoSizeColumn(i);
                sheet.setColumnWidth(i, Math.min(sheet.getColumnWidth(i) + 512, 12000));
            }
            workbook.write(output);
            return output.toByteArray();
        }
    }

    private byte[] json(Connection connection, String table) throws Exception {
        return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(readRows(connection, table));
    }

    private List<Map<String, Object>> parseCsv(MultipartFile file) throws Exception {
        try (Reader reader = new InputStreamReader(stripBom(file.getInputStream()), StandardCharsets.UTF_8);
             CSVParser parser = CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true).get().parse(reader)) {
            List<Map<String, Object>> rows = new ArrayList<>();
            for (CSVRecord record : parser) rows.add(new LinkedHashMap<>(record.toMap()));
            return rows;
        }
    }

    private List<Map<String, Object>> parseExcel(MultipartFile file) throws Exception {
        try (Workbook workbook = WorkbookFactory.create(file.getInputStream())) {
            Sheet sheet = workbook.getSheetAt(0);
            if (sheet.getPhysicalNumberOfRows() == 0) return List.of();
            Row header = sheet.getRow(sheet.getFirstRowNum());
            List<String> headers = new ArrayList<>();
            for (Cell cell : header) headers.add(cell.getStringCellValue());
            List<Map<String, Object>> rows = new ArrayList<>();
            DataFormatter formatter = new DataFormatter();
            for (int i = sheet.getFirstRowNum() + 1; i <= sheet.getLastRowNum(); i++) {
                Row row = sheet.getRow(i);
                if (row == null) continue;
                Map<String, Object> values = new LinkedHashMap<>();
                for (int c = 0; c < headers.size(); c++) values.put(headers.get(c), cellValue(row.getCell(c), formatter));
                rows.add(values);
            }
            return rows;
        }
    }

    private List<Map<String, Object>> parseJson(MultipartFile file) throws Exception {
        return objectMapper.readValue(file.getInputStream(), new TypeReference<>() {});
    }

    private List<Map<String, Object>> readRows(Connection connection, String table) throws SQLException {
        List<Map<String, Object>> rows = new ArrayList<>();
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT * FROM `" + table.replace("`", "``") + "`")) {
            ResultSetMetaData meta = result.getMetaData();
            while (result.next()) {
                Map<String, Object> row = new LinkedHashMap<>();
                for (int i = 1; i <= meta.getColumnCount(); i++) row.put(meta.getColumnLabel(i), result.getObject(i));
                rows.add(row);
            }
        }
        return rows;
    }

    private List<String> columns(Connection connection, String database, String table) throws SQLException {
        List<String> columns = new ArrayList<>();
        try (ResultSet result = connection.getMetaData().getColumns(database, null, table, "%")) {
            while (result.next()) columns.add(result.getString("COLUMN_NAME"));
        }
        return columns;
    }

    private void assertTable(Connection connection, String database, String table) throws SQLException {
        try (ResultSet result = connection.getMetaData().getTables(database, null, table, new String[]{"TABLE"})) {
            if (!result.next()) throw new IllegalArgumentException("表不存在或不是普通数据表：" + table);
        }
    }

    private void writeCell(Cell cell, Object value) {
        if (value == null) return;
        if (value instanceof Number number) cell.setCellValue(number.doubleValue());
        else if (value instanceof Boolean bool) cell.setCellValue(bool);
        else if (value instanceof java.util.Date date) cell.setCellValue(date);
        else cell.setCellValue(String.valueOf(value));
    }

    private Object cellValue(Cell cell, DataFormatter formatter) {
        if (cell == null || cell.getCellType() == CellType.BLANK) return null;
        return switch (cell.getCellType()) {
            case BOOLEAN -> cell.getBooleanCellValue();
            case NUMERIC -> DateUtil.isCellDateFormatted(cell) ? cell.getLocalDateTimeCellValue() : cell.getNumericCellValue();
            case FORMULA -> formatter.formatCellValue(cell);
            default -> cell.getStringCellValue();
        };
    }

    private InputStream stripBom(InputStream input) throws IOException {
        PushbackInputStream stream = new PushbackInputStream(input, 3);
        byte[] bom = stream.readNBytes(3);
        if (!(bom.length == 3 && bom[0] == (byte) 0xEF && bom[1] == (byte) 0xBB && bom[2] == (byte) 0xBF)) stream.unread(bom);
        return stream;
    }

    private String safeName(String name) {
        return name.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    public record ExportResult(String filename, byte[] content) {}
    public record ImportResult(int insertedRows) {}
}
