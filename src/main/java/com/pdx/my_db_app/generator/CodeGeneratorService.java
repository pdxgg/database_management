package com.pdx.my_db_app.generator;

import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Types;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@Service
public class CodeGeneratorService {
    private static final Pattern PACKAGE_PATTERN = Pattern.compile("[a-zA-Z_$][\\w$]*(\\.[a-zA-Z_$][\\w$]*)*");
    private final CodeGeneratorRepository repository;

    public CodeGeneratorService(CodeGeneratorRepository repository) {
        this.repository = repository;
    }

    public byte[] generate(String connectionId, String database, GenerateRequest request) throws Exception {
        validate(request);
        List<CodeGeneratorRepository.TableMeta> tables = repository.loadTables(connectionId, database, request.tables());
        try (ByteArrayOutputStream output = new ByteArrayOutputStream(); ZipOutputStream zip = new ZipOutputStream(output)) {
            for (CodeGeneratorRepository.TableMeta table : tables) generateTable(zip, table, request);
            write(zip, "README.md", readme(request, tables));
            zip.finish();
            return output.toByteArray();
        }
    }

    private void generateTable(ZipOutputStream zip, CodeGeneratorRepository.TableMeta table, GenerateRequest request) throws IOException {
        String className = pascal(table.tableName(), request.tablePrefix());
        String variable = camel(className);
        String business = kebab(variable);
        String javaRoot = "backend/src/main/java/" + request.packageName().replace('.', '/') + "/" + request.moduleName();
        String packageName = request.packageName() + "." + request.moduleName();
        write(zip, javaRoot + "/domain/" + className + ".java", domain(packageName, className, table, request.author()));
        write(zip, javaRoot + "/repository/" + className + "Repository.java", repository(packageName, className, variable, table));
        write(zip, javaRoot + "/service/" + className + "Service.java", service(packageName, className, variable, table));
        write(zip, javaRoot + "/controller/" + className + "Controller.java", controller(packageName, className, variable, business, table));
        write(zip, "frontend/src/api/" + request.moduleName() + "/" + business + ".ts", frontendApi(request.moduleName(), business));
        write(zip, "frontend/src/views/" + request.moduleName() + "/" + business + "/index.vue",
                frontendView(className, variable, request.moduleName(), business, table));
    }

    private String domain(String pkg, String className, CodeGeneratorRepository.TableMeta table, String author) {
        StringBuilder fields = new StringBuilder();
        StringBuilder methods = new StringBuilder();
        for (CodeGeneratorRepository.ColumnMeta column : table.columns()) {
            String field = camel(column.name());
            String type = javaType(column.jdbcType());
            fields.append("    private ").append(type).append(' ').append(field).append(";\n");
            methods.append("\n    public ").append(type).append(" get").append(cap(field)).append("() { return ").append(field).append("; }\n")
                    .append("    public void set").append(cap(field)).append("(").append(type).append(' ').append(field)
                    .append(") { this.").append(field).append(" = ").append(field).append("; }\n");
        }
        return """
                package %s.domain;

                /**
                 * Generated from table %s.
                 * Author: %s
                 * Date: %s
                 */
                public class %s {
                %s%s}
                """.formatted(pkg, table.tableName(), author, LocalDate.now(), className, fields, methods);
    }

    private String repository(String pkg, String className, String variable, CodeGeneratorRepository.TableMeta table) {
        String pkField = camel(table.primaryKey());
        String pkType = javaType(table.columns().stream().filter(CodeGeneratorRepository.ColumnMeta::primaryKey).findFirst().orElseThrow().jdbcType());
        String insertColumns = table.columns().stream().filter(c -> !c.autoIncrement()).map(c -> "`" + c.name() + "`").reduce((a, b) -> a + ", " + b).orElse("");
        String insertValues = table.columns().stream().filter(c -> !c.autoIncrement()).map(c -> ":" + camel(c.name())).reduce((a, b) -> a + ", " + b).orElse("");
        String updates = table.columns().stream().filter(c -> !c.primaryKey() && !c.autoIncrement())
                .map(c -> "`" + c.name() + "`=:" + camel(c.name())).reduce((a, b) -> a + ", " + b).orElse("");
        return """
                package %s.repository;

                import %s.domain.%s;
                import org.springframework.jdbc.core.BeanPropertyRowMapper;
                import org.springframework.jdbc.core.namedparam.BeanPropertySqlParameterSource;
                import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
                import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
                import org.springframework.stereotype.Repository;
                import java.util.List;
                import java.util.Optional;

                @Repository
                public class %sRepository {
                    private final NamedParameterJdbcTemplate jdbc;
                    private final BeanPropertyRowMapper<%s> mapper = BeanPropertyRowMapper.newInstance(%s.class);

                    public %sRepository(NamedParameterJdbcTemplate jdbc) { this.jdbc = jdbc; }

                    public List<%s> findAll() {
                        return jdbc.query("SELECT * FROM `%s` ORDER BY `%s` DESC", mapper);
                    }

                    public Optional<%s> findById(%s id) {
                        return jdbc.query("SELECT * FROM `%s` WHERE `%s`=:id", new MapSqlParameterSource("id", id), mapper).stream().findFirst();
                    }

                    public int insert(%s value) {
                        return jdbc.update("INSERT INTO `%s` (%s) VALUES (%s)", new BeanPropertySqlParameterSource(value));
                    }

                    public int update(%s value) {
                        return jdbc.update("UPDATE `%s` SET %s WHERE `%s`=:%s", new BeanPropertySqlParameterSource(value));
                    }

                    public int deleteById(%s id) {
                        return jdbc.update("DELETE FROM `%s` WHERE `%s`=:id", new MapSqlParameterSource("id", id));
                    }
                }
                """.formatted(pkg, pkg, className, className, className, className, className,
                className, table.tableName(), table.primaryKey(), className, pkType, table.tableName(), table.primaryKey(),
                className, table.tableName(), insertColumns, insertValues, className, table.tableName(), updates,
                table.primaryKey(), pkField, pkType, table.tableName(), table.primaryKey());
    }

    private String service(String pkg, String className, String variable, CodeGeneratorRepository.TableMeta table) {
        String pkType = javaType(table.columns().stream().filter(CodeGeneratorRepository.ColumnMeta::primaryKey).findFirst().orElseThrow().jdbcType());
        return """
                package %s.service;

                import %s.domain.%s;
                import %s.repository.%sRepository;
                import org.springframework.stereotype.Service;
                import java.util.List;

                @Service
                public class %sService {
                    private final %sRepository repository;
                    public %sService(%sRepository repository) { this.repository = repository; }
                    public List<%s> list() { return repository.findAll(); }
                    public %s get(%s id) { return repository.findById(id).orElseThrow(() -> new IllegalArgumentException("Data not found")); }
                    public int create(%s value) { return repository.insert(value); }
                    public int update(%s value) { return repository.update(value); }
                    public int delete(%s id) { return repository.deleteById(id); }
                }
                """.formatted(pkg, pkg, className, pkg, className, className, className, className, className,
                className, className, pkType, className, className, pkType);
    }

    private String controller(String pkg, String className, String variable, String business, CodeGeneratorRepository.TableMeta table) {
        String pkType = javaType(table.columns().stream().filter(CodeGeneratorRepository.ColumnMeta::primaryKey).findFirst().orElseThrow().jdbcType());
        return """
                package %s.controller;

                import %s.domain.%s;
                import %s.service.%sService;
                import org.springframework.web.bind.annotation.*;
                import java.util.List;
                import java.util.Map;

                @RestController
                @RequestMapping("/api/%s")
                public class %sController {
                    private final %sService service;
                    public %sController(%sService service) { this.service = service; }
                    @GetMapping public List<%s> list() { return service.list(); }
                    @GetMapping("/{id}") public %s get(@PathVariable %s id) { return service.get(id); }
                    @PostMapping public Map<String, Integer> create(@RequestBody %s value) { return Map.of("affectedRows", service.create(value)); }
                    @PutMapping public Map<String, Integer> update(@RequestBody %s value) { return Map.of("affectedRows", service.update(value)); }
                    @DeleteMapping("/{id}") public Map<String, Integer> delete(@PathVariable %s id) { return Map.of("affectedRows", service.delete(id)); }
                }
                """.formatted(pkg, pkg, className, pkg, className, business, className, className, className, className,
                className, className, pkType, className, className, pkType);
    }

    private String frontendApi(String module, String business) {
        return """
                import axios from 'axios'
                const base = '/api/%s'
                export const list = () => axios.get(base)
                export const getOne = (id: unknown) => axios.get(`${base}/${id}`)
                export const create = (data: unknown) => axios.post(base, data)
                export const update = (data: unknown) => axios.put(base, data)
                export const remove = (id: unknown) => axios.delete(`${base}/${id}`)
                """.formatted(business);
    }

    private String frontendView(String className, String variable, String module, String business, CodeGeneratorRepository.TableMeta table) {
        String pk = camel(table.primaryKey());
        StringBuilder tableColumns = new StringBuilder();
        StringBuilder formItems = new StringBuilder();
        for (CodeGeneratorRepository.ColumnMeta column : table.columns()) {
            String field = camel(column.name());
            tableColumns.append("      <el-table-column prop=\"").append(field).append("\" label=\"").append(column.name()).append("\" min-width=\"140\" />\n");
            if (!column.autoIncrement()) {
                formItems.append("      <el-form-item label=\"").append(column.name()).append("\"><el-input v-model=\"form.").append(field).append("\" /></el-form-item>\n");
            }
        }
        return """
                <script setup lang="ts">
                import { reactive, ref, onMounted } from 'vue'
                import { ElMessage, ElMessageBox } from 'element-plus'
                import * as api from '@/api/%s/%s'
                const rows = ref<Record<string, unknown>[]>([])
                const selected = ref<Record<string, unknown>[]>([])
                const dialog = ref(false)
                const editing = ref(false)
                const form = reactive<Record<string, unknown>>({})
                const load = async () => rows.value = (await api.list()).data
                const openAdd = () => { Object.keys(form).forEach(k => delete form[k]); editing.value = false; dialog.value = true }
                const openEdit = (row: Record<string, unknown>) => { Object.assign(form, row); editing.value = true; dialog.value = true }
                const save = async () => { editing.value ? await api.update(form) : await api.create(form); dialog.value = false; await load(); ElMessage.success('保存成功') }
                const del = async (row: Record<string, unknown>) => { await ElMessageBox.confirm('确定删除该数据吗？'); await api.remove(row.%s); await load() }
                onMounted(load)
                </script>

                <template>
                  <div style="padding: 20px">
                    <div style="margin-bottom: 14px"><el-button type="primary" @click="openAdd">新增</el-button><el-button @click="load">刷新</el-button></div>
                    <el-table :data="rows" border @selection-change="selected = $event">
                      <el-table-column type="selection" width="46" />
                %s      <el-table-column label="操作" width="140" fixed="right"><template #default="{ row }"><el-button link type="primary" @click="openEdit(row)">编辑</el-button><el-button link type="danger" @click="del(row)">删除</el-button></template></el-table-column>
                    </el-table>
                    <el-dialog v-model="dialog" :title="editing ? '编辑%s' : '新增%s'" width="600px">
                      <el-form label-width="130px">
                %s      </el-form>
                      <template #footer><el-button @click="dialog = false">取消</el-button><el-button type="primary" @click="save">保存</el-button></template>
                    </el-dialog>
                  </div>
                </template>
                """.formatted(module, business, pk, tableColumns, className, className, formItems);
    }

    private String readme(GenerateRequest request, List<CodeGeneratorRepository.TableMeta> tables) {
        return """
                # Generated CRUD Code

                本压缩包由 My DB App 代码生成器生成，包含 Spring Boot JDBC 三层 CRUD 和 Vue 3 + Element Plus 页面。

                ## 目录

                - `backend/src/main/java`：复制到目标 Spring Boot 项目的 `src/main/java`
                - `frontend/src/api`：复制到目标 Vue 项目的 `src/api`
                - `frontend/src/views`：复制到目标 Vue 项目的 `src/views`

                ## 后端接入

                1. 目标项目需要 Spring Web、Spring JDBC 和 MySQL Connector。
                2. 配置目标项目的 `spring.datasource.url/username/password`。
                3. 将 `backend/src/main/java` 下的包复制到目标项目相同目录。
                4. 确保 Spring Boot 启动类能够扫描包 `%s.%s`。
                5. 生成的接口路径为 `/api/{表业务名}`。

                ## 前端接入

                1. 目标项目需要 Vue 3、Element Plus、axios。
                2. 复制 `frontend/src/api` 和 `frontend/src/views`。
                3. 为每个页面添加路由，例如：

                ```ts
                { path: '/%s/example', component: () => import('@/views/%s/example/index.vue') }
                ```

                4. 开发环境将 `/api` 代理到后端服务。
                5. 根据目标项目的 axios 封装、权限系统和分页组件调整生成页面。

                ## 注意

                - 生成器要求每张表有且只有一个主键。
                - 生成代码是可运行的基础 CRUD，请在正式使用前补充参数校验、鉴权、分页和业务规则。
                - 本次生成表：%s
                """.formatted(request.packageName(), request.moduleName(), request.moduleName(), request.moduleName(),
                tables.stream().map(CodeGeneratorRepository.TableMeta::tableName).reduce((a, b) -> a + ", " + b).orElse(""));
    }

    private void validate(GenerateRequest request) {
        if (request == null) throw new IllegalArgumentException("生成配置不能为空");
        if (!PACKAGE_PATTERN.matcher(request.packageName()).matches()) throw new IllegalArgumentException("Java 包名无效");
        if (!request.moduleName().matches("[a-zA-Z][\\w]*")) throw new IllegalArgumentException("模块名无效");
    }

    private void write(ZipOutputStream zip, String path, String content) throws IOException {
        zip.putNextEntry(new ZipEntry(path));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private String javaType(int jdbcType) {
        return switch (jdbcType) {
            case Types.TINYINT, Types.SMALLINT, Types.INTEGER -> "Integer";
            case Types.BIGINT -> "Long";
            case Types.FLOAT, Types.REAL, Types.DOUBLE, Types.NUMERIC, Types.DECIMAL -> "java.math.BigDecimal";
            case Types.DATE, Types.TIME, Types.TIMESTAMP, Types.TIMESTAMP_WITH_TIMEZONE -> "java.time.LocalDateTime";
            case Types.BOOLEAN, Types.BIT -> "Boolean";
            case Types.BINARY, Types.VARBINARY, Types.LONGVARBINARY, Types.BLOB -> "byte[]";
            default -> "String";
        };
    }

    private String pascal(String value, String prefix) {
        String cleaned = prefix != null && !prefix.isBlank() && value.startsWith(prefix) ? value.substring(prefix.length()) : value;
        StringBuilder result = new StringBuilder();
        for (String part : cleaned.split("[^a-zA-Z0-9]+")) if (!part.isBlank()) result.append(cap(part.toLowerCase(Locale.ROOT)));
        return result.isEmpty() ? "GeneratedEntity" : result.toString();
    }

    private String camel(String value) {
        String pascal = pascal(value, "");
        return Character.toLowerCase(pascal.charAt(0)) + pascal.substring(1);
    }

    private String cap(String value) {
        return Character.toUpperCase(value.charAt(0)) + value.substring(1);
    }

    private String kebab(String value) {
        return value.replaceAll("([a-z0-9])([A-Z])", "$1-$2").toLowerCase(Locale.ROOT);
    }

    public record GenerateRequest(List<String> tables, String packageName, String moduleName, String tablePrefix, String author) {}
}
