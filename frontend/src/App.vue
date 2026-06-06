<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import type { UploadFile } from 'element-plus'
import { api, enc } from './api'

type Profile = { id?: string; name: string; host: string; port: number; username: string; password?: string; defaultDatabase?: string }
type DbTable = { name: string; type: string }
type Column = { name: string; type: string; size: number; nullable: boolean; defaultValue?: unknown; autoIncrement: boolean; primaryKey: boolean }
type ExplainResult = { columns: string[]; rows: Record<string, unknown>[]; error?: string }
type QueryResult = { columns: string[]; rows: Record<string, unknown>[]; affectedRows: number; rowCount: number; elapsedMs: number; explain?: ExplainResult }

const profiles = ref<Profile[]>([])
const selectedConnection = ref<Profile>()
const connectionDatabases = reactive<Record<string, string[]>>({})
const tables = reactive<Record<string, DbTable[]>>({})
const selectedDatabase = ref('')
const selectedTable = ref('')
const activeTab = ref('data')
const rows = ref<Record<string, unknown>[]>([])
const rowColumns = ref<string[]>([])
const primaryKeys = ref<string[]>([])
const tableColumns = ref<Column[]>([])
const selectedRows = ref<Record<string, unknown>[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(50)
const search = ref('')
const loading = ref(false)
const configLocation = ref('')
const connectionDialog = ref(false)
const rowDialog = ref(false)
const batchDialog = ref(false)
const exportDialog = ref(false)
const importDialog = ref(false)
const codegenDialog = ref(false)
const backupDialog = ref(false)
const rowMode = ref<'insert' | 'edit'>('insert')
const connectionForm = reactive<Profile>({ name: '', host: '127.0.0.1', port: 3306, username: 'root', password: '' })
const rowForm = reactive<Record<string, unknown>>({})
const originalKeys = reactive<Record<string, unknown>>({})
const nullFields = ref<string[]>([])
const sql = ref('SELECT VERSION();')
const batchField = ref('')
const batchValue = ref('')
const queryResult = ref<QueryResult>()
const queryResultTab = ref('result')
const exportDatabase = ref('')
const exportTables = ref<string[]>([])
const exportMode = ref<'insert-sql' | 'structure-sql' | 'full-sql' | 'csv' | 'excel' | 'json'>('full-sql')
const importTable = ref('')
const importFile = ref<File>()
const importing = ref(false)
const codegenTables = ref<string[]>([])
const codegenForm = reactive({ packageName: 'com.example.app', moduleName: 'system', tablePrefix: '', author: '' })
const restoreFile = ref<File>()
const restoring = ref(false)
const backingUp = ref(false)

const hasPrimaryKey = computed(() => primaryKeys.value.length > 0)
const databases = computed(() => selectedConnection.value?.id ? connectionDatabases[selectedConnection.value.id] || [] : [])
const base = computed(() => selectedConnection.value
  ? `/connections/${selectedConnection.value.id}/databases/${enc(selectedDatabase.value)}/tables/${enc(selectedTable.value)}`
  : '')

async function loadProfiles() {
  profiles.value = (await api.get('/connections')).data
  configLocation.value = (await api.get('/connections/config-location')).data.path
  const savedIds = JSON.parse(localStorage.getItem('my-db-app-connected') || '[]') as string[]
  for (const profile of profiles.value.filter(item => savedIds.includes(item.id || ''))) {
    await connect(profile, true).catch(() => disconnect(profile))
  }
}

function newConnection() {
  Object.assign(connectionForm, { id: undefined, name: '', host: '127.0.0.1', port: 3306, username: 'root', password: '', defaultDatabase: '' })
  connectionDialog.value = true
}

function editConnection(profile: Profile) {
  Object.assign(connectionForm, profile, { password: '' })
  connectionDialog.value = true
}

async function testForm() {
  const response = await api.post('/connections/test', connectionForm)
  ElMessage.success(`连接成功：MySQL ${response.data.version}`)
}

async function saveConnection() {
  await api.post('/connections', connectionForm)
  connectionDialog.value = false
  await loadProfiles()
  ElMessage.success('连接已保存')
}

async function removeConnection(profile: Profile) {
  await ElMessageBox.confirm(`确定删除连接“${profile.name}”吗？`, '删除连接', { type: 'warning' })
  await api.delete(`/connections/${profile.id}`)
  disconnect(profile)
  await loadProfiles()
}

function persistConnected() {
  localStorage.setItem('my-db-app-connected', JSON.stringify(Object.keys(connectionDatabases)))
}

function disconnect(profile: Profile) {
  if (!profile.id) return
  delete connectionDatabases[profile.id]
  Object.keys(tables).filter(key => key.startsWith(`${profile.id}:`)).forEach(key => delete tables[key])
  if (selectedConnection.value?.id === profile.id) {
    selectedConnection.value = undefined
    selectedDatabase.value = ''
    selectedTable.value = ''
  }
  persistConnected()
}

async function connect(profile: Profile, silent = false) {
  loading.value = true
  try {
    await api.post(`/connections/${profile.id}/test`)
    connectionDatabases[profile.id!] = (await api.get(`/connections/${profile.id}/databases`)).data
    selectedConnection.value = profile
    persistConnected()
    if (!silent) ElMessage.success(`连接“${profile.name}”成功`)
  } finally {
    loading.value = false
  }
}

function tableKey(connectionId: string, database: string) {
  return `${connectionId}:${database}`
}

async function loadTables(profile: Profile, database: string) {
  if (!profile.id || tables[tableKey(profile.id, database)]) return
  tables[tableKey(profile.id, database)] = (await api.get(`/connections/${profile.id}/databases/${enc(database)}/tables`)).data
}

function selectDatabase(profile: Profile, database: string) {
  selectedConnection.value = profile
  selectedDatabase.value = database
  selectedTable.value = ''
  activeTab.value = 'data'
}

async function openTable(profile: Profile, database: string, table: string) {
  selectedConnection.value = profile
  selectedDatabase.value = database
  selectedTable.value = table
  activeTab.value = 'data'
  page.value = 1
  await Promise.all([loadRows(), loadColumns()])
}

async function loadRows() {
  if (!base.value) return
  loading.value = true
  try {
    const response = await api.get(`${base.value}/rows`, { params: { page: page.value, size: pageSize.value, search: search.value } })
    rows.value = response.data.rows
    rowColumns.value = response.data.columns
    primaryKeys.value = response.data.primaryKeys
    total.value = response.data.total
    selectedRows.value = []
  } finally {
    loading.value = false
  }
}

async function loadColumns() {
  if (base.value) tableColumns.value = (await api.get(`${base.value}/columns`)).data
}

function openInsert() {
  rowMode.value = 'insert'
  Object.keys(rowForm).forEach(key => delete rowForm[key])
  tableColumns.value.filter(column => !column.autoIncrement).forEach(column => rowForm[column.name] = null)
  nullFields.value = tableColumns.value.filter(column => !column.autoIncrement && column.nullable).map(column => column.name)
  rowDialog.value = true
}

function openEdit(row: Record<string, unknown>) {
  rowMode.value = 'edit'
  Object.keys(rowForm).forEach(key => delete rowForm[key])
  Object.keys(originalKeys).forEach(key => delete originalKeys[key])
  Object.assign(rowForm, row)
  nullFields.value = Object.keys(row).filter(key => row[key] === null)
  primaryKeys.value.forEach(key => originalKeys[key] = row[key])
  rowDialog.value = true
}

async function saveRow() {
  const formValues = Object.fromEntries(Object.entries(rowForm).map(([key, value]) => [key, nullFields.value.includes(key) ? null : value]))
  if (rowMode.value === 'insert') {
    const values = Object.fromEntries(Object.entries(formValues).filter(([, value]) => value !== ''))
    await api.post(`${base.value}/rows`, values)
  } else {
    await api.put(`${base.value}/rows`, { keys: originalKeys, values: formValues })
  }
  rowDialog.value = false
  await loadRows()
  ElMessage.success('数据已保存')
}

async function deleteRows(targets = selectedRows.value) {
  if (!targets.length) return ElMessage.warning('请选择要删除的数据')
  await ElMessageBox.confirm(`确定删除选中的 ${targets.length} 条数据吗？此操作不可撤销。`, '删除数据', { type: 'warning' })
  const keys = targets.map(row => Object.fromEntries(primaryKeys.value.map(key => [key, row[key]])))
  await api.delete(`${base.value}/rows`, { data: keys })
  await loadRows()
  ElMessage.success('数据已删除')
}

async function batchUpdate() {
  if (!selectedRows.value.length || !batchField.value) return
  await ElMessageBox.confirm(`确定将选中的 ${selectedRows.value.length} 条数据的“${batchField.value}”修改为指定值吗？`, '批量修改', { type: 'warning' })
  const keyRows = selectedRows.value.map(row => Object.fromEntries(primaryKeys.value.map(key => [key, row[key]])))
  await api.put(`${base.value}/rows/batch`, { keyRows, values: { [batchField.value]: batchValue.value } })
  batchDialog.value = false
  await loadRows()
  ElMessage.success('批量修改完成')
}

async function executeSql() {
  if (!selectedConnection.value) return ElMessage.warning('请先连接数据库')
  const risk = (await api.post(`/connections/${selectedConnection.value.id}/query/risk`, { sql: sql.value })).data
  let confirmed = false
  if (risk.dangerous) {
    await ElMessageBox.confirm(`${risk.reason}。确定仍要执行吗？`, '危险 SQL 二次确认', {
      type: 'error', confirmButtonText: '确认执行危险 SQL', cancelButtonText: '取消'
    })
    confirmed = true
  }
  queryResult.value = (await api.post(`/connections/${selectedConnection.value.id}/query`,
    { database: selectedDatabase.value || undefined, sql: sql.value, confirmed })).data
  queryResultTab.value = 'result'
  ElMessage.success(`执行完成，耗时 ${queryResult.value?.elapsedMs} ms`)
}

function explainRisk(row: Record<string, unknown>) {
  const accessType = String(row.type || '').toUpperCase()
  const key = row.key
  if (accessType === 'ALL') return { level: 'danger', text: '全表扫描' }
  if (!key && !['SYSTEM', 'CONST'].includes(accessType)) return { level: 'warning', text: '未使用索引' }
  if (['INDEX', 'RANGE'].includes(accessType)) return { level: 'warning', text: '建议关注' }
  return { level: 'success', text: '索引访问' }
}

function explainDescription(column: string) {
  const descriptions: Record<string, string> = {
    id: '查询执行步骤编号。数字越大通常越先执行；相同 id 表示同一执行层级。',
    select_type: '查询类型，例如 SIMPLE 普通查询、PRIMARY 最外层查询、SUBQUERY 子查询、DERIVED 派生表。',
    table: '当前执行步骤访问的表、派生表或临时结果名称。',
    partitions: '实际访问的分区。为空表示表未分区或没有使用分区裁剪。',
    type: '访问类型，性能通常从好到差为 system、const、eq_ref、ref、range、index、ALL。ALL 表示全表扫描。',
    possible_keys: '优化器认为可能使用的索引列表。为空表示没有可用索引。',
    key: '优化器最终实际选择的索引。为空表示未使用索引。',
    key_len: '实际使用的索引字节长度，可用于判断联合索引使用了多少列。',
    ref: '与索引列进行比较的常量或字段。',
    rows: '优化器预计需要扫描的行数，是判断查询成本的重要指标。',
    filtered: '经过当前表条件过滤后预计保留的行百分比。',
    Extra: '额外执行信息。Using index 通常较好；Using filesort、Using temporary 通常需要重点优化。'
  }
  return descriptions[column] || 'MySQL EXPLAIN 返回的执行计划字段。不同 MySQL 版本可能具有不同含义。'
}

function explainShortDescription(column: string) {
  const descriptions: Record<string, string> = {
    id: '执行步骤编号',
    select_type: '查询类型',
    table: '访问表或结果集',
    partitions: '访问分区',
    type: '访问类型',
    possible_keys: '可能使用的索引',
    key: '实际使用的索引',
    key_len: '使用索引长度',
    ref: '索引比较对象',
    rows: '预计扫描行数',
    filtered: '预计过滤比例',
    Extra: '额外执行信息'
  }
  return descriptions[column] || '执行计划字段'
}

function onRestoreFileChange(file: UploadFile) {
  restoreFile.value = file.raw
}

async function downloadConnectionBackup() {
  if (!selectedConnection.value?.id) return ElMessage.warning('请先选择连接')
  backingUp.value = true
  try {
    const response = await api.get(`/connections/${selectedConnection.value.id}/backup`, { responseType: 'blob', timeout: 0 })
    const url = URL.createObjectURL(response.data)
    const link = document.createElement('a')
    const now = new Date()
    const stamp = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}-${String(now.getHours()).padStart(2, '0')}-${String(now.getMinutes()).padStart(2, '0')}`
    link.href = url
    link.download = `mysql-backup-${stamp}.sql`
    link.click()
    URL.revokeObjectURL(url)
    ElMessage.success('连接备份已导出')
  } finally {
    backingUp.value = false
  }
}

async function restoreConnectionBackup() {
  if (!selectedConnection.value?.id || !restoreFile.value) return ElMessage.warning('请拖入 SQL 备份文件')
  await ElMessageBox.confirm('恢复操作会覆盖备份文件中涉及的数据库和数据，现有同名表数据将被删除。确定继续吗？', '高风险：备份恢复覆盖', {
    type: 'error', confirmButtonText: '确认覆盖恢复', cancelButtonText: '取消'
  })
  const form = new FormData()
  form.append('file', restoreFile.value)
  restoring.value = true
  try {
    const response = await api.post(`/connections/${selectedConnection.value.id}/backup/restore`, form, { timeout: 0 })
    ElMessage.success(`恢复完成，共执行 ${response.data.executedStatements} 条 SQL`)
    restoreFile.value = undefined
    backupDialog.value = false
    await connect(selectedConnection.value, true)
  } finally {
    restoring.value = false
  }
}

function download(kind: 'csv' | 'structure' | 'sql') {
  window.open(`/api${base.value}/export/${kind}`, '_blank')
}

async function openBatchExport(profile: Profile, database: string) {
  selectedConnection.value = profile
  selectedDatabase.value = database
  await loadTables(profile, database)
  exportDatabase.value = database
  exportTables.value = (tables[tableKey(profile.id!, database)] || []).filter(table => table.type === 'TABLE').map(table => table.name)
  exportMode.value = 'full-sql'
  exportDialog.value = true
}

async function batchExport() {
  if (!selectedConnection.value?.id || !exportTables.value.length) return ElMessage.warning('请选择要导出的表')
  const isDataFormat = ['csv', 'excel', 'json'].includes(exportMode.value)
  const endpoint = isDataFormat ? `data/${exportMode.value}` : exportMode.value
  const response = await api.post(`/connections/${selectedConnection.value.id}/databases/${enc(exportDatabase.value)}/export/${endpoint}`,
    { tables: exportTables.value }, { responseType: 'blob' })
  const url = URL.createObjectURL(response.data)
  const link = document.createElement('a')
  link.href = url
  const now = new Date()
  const stamp = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}-${String(now.getHours()).padStart(2, '0')}-${String(now.getMinutes()).padStart(2, '0')}`
  const suffix = exportMode.value === 'insert-sql' ? 'data.sql' : exportMode.value === 'structure-sql' ? 'structure.sql' : exportMode.value === 'full-sql' ? 'structure-data.sql' : `${exportMode.value}-${stamp}.zip`
  link.download = `${exportDatabase.value}-${suffix}`
  link.click()
  URL.revokeObjectURL(url)
  exportDialog.value = false
}

function onImportFileChange(file: UploadFile) {
  importFile.value = file.raw
}

async function importTableData() {
  if (!selectedConnection.value?.id || !selectedDatabase.value || !importTable.value || !importFile.value) return ElMessage.warning('请选择目标表和导入文件')
  await ElMessageBox.confirm(`将向表“${importTable.value}”批量插入文件中的数据，确定继续吗？`, '导入数据确认', { type: 'warning' })
  const form = new FormData()
  form.append('file', importFile.value)
  importing.value = true
  try {
    const response = await api.post(`/connections/${selectedConnection.value.id}/databases/${enc(selectedDatabase.value)}/tables/${enc(importTable.value)}/import`,
      form, { timeout: 0 })
    ElMessage.success(`导入完成，成功插入 ${response.data.insertedRows} 行`)
    importDialog.value = false
    importFile.value = undefined
    if (selectedTable.value === importTable.value) await loadRows()
  } finally {
    importing.value = false
  }
}

async function openImportData() {
  if (!selectedConnection.value || !selectedDatabase.value) return ElMessage.warning('请先选择数据库')
  await loadTables(selectedConnection.value, selectedDatabase.value)
  importTable.value = selectedTable.value
  importDialog.value = true
}

async function openSelectedDatabaseExport() {
  if (!selectedConnection.value || !selectedDatabase.value) return ElMessage.warning('请先在左侧选择数据库')
  await openBatchExport(selectedConnection.value, selectedDatabase.value)
}

function selectAllExportTables() {
  exportTables.value = (tables[tableKey(selectedConnection.value?.id || '', exportDatabase.value)] || [])
    .filter(table => table.type === 'TABLE').map(table => table.name)
}

async function openCodeGeneration() {
  if (!selectedConnection.value || !selectedDatabase.value) return ElMessage.warning('请先在左侧选择数据库')
  await loadTables(selectedConnection.value, selectedDatabase.value)
  codegenTables.value = (tables[tableKey(selectedConnection.value.id!, selectedDatabase.value)] || [])
    .filter(table => table.type === 'TABLE').map(table => table.name)
  codegenDialog.value = true
}

async function generateCode() {
  if (!selectedConnection.value?.id || !codegenTables.value.length) return ElMessage.warning('请选择要生成代码的表')
  const response = await api.post(`/connections/${selectedConnection.value.id}/databases/${enc(selectedDatabase.value)}/code-generation`,
    { ...codegenForm, tables: codegenTables.value }, { responseType: 'blob', timeout: 120000 })
  const url = URL.createObjectURL(response.data)
  const link = document.createElement('a')
  link.href = url
  link.download = `${selectedDatabase.value}-crud-code.zip`
  link.click()
  URL.revokeObjectURL(url)
  codegenDialog.value = false
  ElMessage.success('代码生成完成，ZIP 包内包含接入说明')
}

function selectAllCodegenTables() {
  codegenTables.value = (tables[tableKey(selectedConnection.value?.id || '', selectedDatabase.value)] || [])
    .filter(table => table.type === 'TABLE').map(table => table.name)
}

function inputKind(column: Column) {
  const type = column.type.toUpperCase()
  if (type.includes('TEXT') || type.includes('JSON') || type.includes('BLOB')) return 'textarea'
  return 'text'
}

function toggleNull(column: string, checked: unknown) {
  if (Boolean(checked) && !nullFields.value.includes(column)) nullFields.value.push(column)
  if (!Boolean(checked)) nullFields.value = nullFields.value.filter(item => item !== column)
}

onMounted(() => loadProfiles().catch(error => ElMessage.error(error.message)))
</script>

<template>
  <el-container class="shell">
    <el-header class="topbar">
      <div class="brand"><span class="logo">DB</span><strong>My DB App</strong></div>
      <div class="toolbar">
        <el-button type="primary" @click="newConnection">新建连接</el-button>
        <el-button :disabled="!selectedConnection" @click="activeTab = 'sql'">SQL 查询</el-button>
        <el-button :disabled="!selectedConnection || !selectedDatabase" @click="openSelectedDatabaseExport">批量导出</el-button>
        <el-button :disabled="!selectedConnection || !selectedDatabase" @click="openImportData">导入数据</el-button>
        <el-button :disabled="!selectedConnection || !selectedDatabase" @click="openCodeGeneration">代码生成</el-button>
        <el-button :disabled="!selectedConnection" @click="backupDialog = true">备份与恢复</el-button>
        <el-tooltip :content="`配置目录：${configLocation}`"><el-button>配置位置</el-button></el-tooltip>
      </div>
    </el-header>
    <el-container>
      <el-aside width="290px" class="sidebar">
        <div class="side-title">数据库连接</div>
        <div v-if="!profiles.length" class="empty">暂无连接，点击顶部“新建连接”</div>
        <div v-for="profile in profiles" :key="profile.id" class="connection">
          <div class="connection-head" :class="{ active: selectedConnection?.id === profile.id }" @dblclick="connect(profile)">
            <span class="status" :class="{ online: profile.id && connectionDatabases[profile.id] }"></span>
            <span class="connection-name" @click="connect(profile)">{{ profile.name }}</span>
            <el-dropdown trigger="click">
              <span class="more">•••</span>
              <template #dropdown><el-dropdown-menu>
                <el-dropdown-item @click="connect(profile)">连接</el-dropdown-item>
                <el-dropdown-item :disabled="!profile.id || !connectionDatabases[profile.id]" @click="disconnect(profile)">断开</el-dropdown-item>
                <el-dropdown-item @click="editConnection(profile)">编辑</el-dropdown-item>
                <el-dropdown-item divided @click="removeConnection(profile)">删除</el-dropdown-item>
              </el-dropdown-menu></template>
            </el-dropdown>
          </div>
          <div v-if="profile.id && connectionDatabases[profile.id]" class="tree">
            <details v-for="database in connectionDatabases[profile.id]" :key="database" @toggle="loadTables(profile, database)">
              <summary @click="selectDatabase(profile, database)">
                <span>▱ {{ database }}</span>
                <button class="tree-export" title="批量导出" @click.prevent.stop="openBatchExport(profile, database)">导出</button>
              </summary>
              <div v-for="table in tables[tableKey(profile.id, database)]" :key="table.name" class="table-link"
                   :class="{ active: selectedConnection?.id === profile.id && selectedDatabase === database && selectedTable === table.name }"
                   @click="openTable(profile, database, table.name)">
                {{ table.type === 'VIEW' ? '◇' : '▦' }} {{ table.name }}
              </div>
            </details>
          </div>
        </div>
      </el-aside>
      <el-main class="workspace" v-loading="loading">
        <div v-if="!selectedTable && activeTab !== 'sql'" class="welcome">
          <div class="welcome-icon">SQL</div>
          <h2>{{ selectedDatabase ? `已选择数据库：${selectedDatabase}` : '连接数据库开始工作' }}</h2>
          <p>{{ selectedDatabase ? '可以批量导出多张表，或继续打开数据表。' : '选择左侧连接，然后展开数据库并打开数据表。' }}</p>
          <el-button v-if="selectedDatabase" type="primary" @click="openSelectedDatabaseExport">批量导出表结构和数据</el-button>
          <el-button v-if="selectedDatabase" @click="openCodeGeneration">生成 CRUD 代码</el-button>
        </div>
        <el-tabs v-else v-model="activeTab" class="tabs">
          <el-tab-pane v-if="selectedTable" :label="`${selectedDatabase}.${selectedTable}`" name="data">
            <div class="actionbar">
              <el-input v-model="search" placeholder="搜索当前表..." clearable @keyup.enter="page = 1; loadRows()" />
              <el-button @click="loadRows">刷新</el-button>
              <el-button type="primary" @click="openInsert">新增</el-button>
              <el-button :disabled="!hasPrimaryKey || !selectedRows.length" @click="batchDialog = true">批量修改</el-button>
              <el-button type="danger" :disabled="!hasPrimaryKey || !selectedRows.length" @click="deleteRows()">批量删除</el-button>
              <el-dropdown>
                <el-button>导出</el-button>
                <template #dropdown><el-dropdown-menu>
                  <el-dropdown-item @click="download('csv')">导出 CSV 数据</el-dropdown-item>
                  <el-dropdown-item @click="download('structure')">导出表结构 SQL</el-dropdown-item>
                  <el-dropdown-item @click="download('sql')">导出表结构和数据 SQL</el-dropdown-item>
                </el-dropdown-menu></template>
              </el-dropdown>
            </div>
            <el-table :data="rows" border height="calc(100vh - 240px)" @selection-change="selectedRows = $event">
              <el-table-column type="selection" width="44" :selectable="() => hasPrimaryKey" />
              <el-table-column v-for="column in rowColumns" :key="column" :prop="column" :label="column" min-width="150" show-overflow-tooltip />
              <el-table-column label="操作" fixed="right" width="130">
                <template #default="{ row }">
                  <el-button link type="primary" :disabled="!hasPrimaryKey" @click="openEdit(row)">编辑</el-button>
                  <el-button link type="danger" :disabled="!hasPrimaryKey" @click="deleteRows([row])">删除</el-button>
                </template>
              </el-table-column>
            </el-table>
            <div class="pager">
              <span v-if="!hasPrimaryKey" class="warning">该表没有主键，仅允许查询和新增</span>
              <el-pagination v-model:current-page="page" v-model:page-size="pageSize" :total="total"
                             :page-sizes="[20, 50, 100, 200]" layout="total, sizes, prev, pager, next" @change="loadRows" />
            </div>
          </el-tab-pane>
          <el-tab-pane v-if="selectedTable" label="表结构" name="structure">
            <el-table :data="tableColumns" border>
              <el-table-column prop="name" label="字段" />
              <el-table-column prop="type" label="类型" />
              <el-table-column prop="size" label="长度" />
              <el-table-column prop="primaryKey" label="主键"><template #default="{ row }">{{ row.primaryKey ? '是' : '' }}</template></el-table-column>
              <el-table-column prop="nullable" label="允许空"><template #default="{ row }">{{ row.nullable ? '是' : '否' }}</template></el-table-column>
              <el-table-column prop="autoIncrement" label="自增"><template #default="{ row }">{{ row.autoIncrement ? '是' : '' }}</template></el-table-column>
              <el-table-column prop="defaultValue" label="默认值" />
            </el-table>
          </el-tab-pane>
          <el-tab-pane label="SQL 查询" name="sql">
            <div class="sql-head">
              <el-select v-model="selectedDatabase" placeholder="选择数据库" clearable><el-option v-for="db in databases" :key="db" :label="db" :value="db" /></el-select>
              <el-button type="primary" @click="executeSql">执行 SQL</el-button>
            </div>
            <el-input v-model="sql" type="textarea" :rows="10" class="sql-editor" spellcheck="false" />
            <div v-if="queryResult" class="query-meta">
              <span>执行耗时 <strong>{{ queryResult.elapsedMs }} ms</strong></span>
              <span v-if="queryResult.affectedRows >= 0">影响行数 <strong>{{ queryResult.affectedRows }}</strong></span>
              <span v-else>返回行数 <strong>{{ queryResult.rowCount }}</strong></span>
              <span>最大返回限制 <strong>500</strong></span>
            </div>
            <el-tabs v-if="queryResult" v-model="queryResultTab" class="query-result-tabs">
              <el-tab-pane :label="`查询结果 (${queryResult.rowCount})`" name="result">
                <el-table v-if="queryResult.columns.length" :data="queryResult.rows" border height="calc(100vh - 535px)" empty-text="查询成功，没有返回数据">
                  <el-table-column type="index" label="#" width="58" fixed />
                  <el-table-column v-for="column in queryResult.columns" :key="column" :prop="column" :label="column" min-width="150" show-overflow-tooltip />
                </el-table>
                <el-empty v-else :description="queryResult.affectedRows >= 0 ? `SQL 执行成功，影响 ${queryResult.affectedRows} 行` : '查询成功，没有返回字段'" />
              </el-tab-pane>
              <el-tab-pane v-if="queryResult.explain" label="执行计划 EXPLAIN" name="explain">
                <el-alert v-if="queryResult.explain.error" :title="`EXPLAIN 执行失败：${queryResult.explain.error}`" type="warning" :closable="false" />
                <template v-else>
                  <div class="explain-summary">
                    <div><span>执行步骤</span><strong>{{ queryResult.explain.rows.length }}</strong></div>
                    <div><span>预计扫描行数</span><strong>{{ queryResult.explain.rows.reduce((sum, row) => sum + Number(row.rows || 0), 0) }}</strong></div>
                    <div><span>全表扫描</span><strong class="danger-text">{{ queryResult.explain.rows.filter(row => String(row.type).toUpperCase() === 'ALL').length }}</strong></div>
                  </div>
                  <el-table :data="queryResult.explain.rows" border height="calc(100vh - 600px)">
                    <el-table-column label="分析" width="105" fixed>
                      <template #default="{ row }"><el-tag :type="explainRisk(row).level" effect="light">{{ explainRisk(row).text }}</el-tag></template>
                    </el-table-column>
                    <el-table-column v-for="column in queryResult.explain.columns" :key="column" :prop="column" min-width="155" show-overflow-tooltip>
                      <template #header>
                        <div class="explain-header">
                          <strong>{{ column }}</strong>
                          <span>{{ explainShortDescription(column) }}</span>
                        </div>
                      </template>
                    </el-table-column>
                  </el-table>
                  <div class="explain-help">
                    <strong>性能分析提示：</strong>
                    `type=ALL` 表示全表扫描；`key` 为空表示没有使用索引；`rows` 是预计扫描行数；`Extra` 中出现 Using filesort 或 Using temporary 时建议重点检查。
                  </div>
                </template>
              </el-tab-pane>
            </el-tabs>
          </el-tab-pane>
        </el-tabs>
      </el-main>
    </el-container>
  </el-container>

  <el-dialog v-model="connectionDialog" :title="connectionForm.id ? '编辑连接' : '新建连接'" width="520px">
    <el-form label-width="90px">
      <el-form-item label="连接名称"><el-input v-model="connectionForm.name" /></el-form-item>
      <el-form-item label="主机"><el-input v-model="connectionForm.host" /></el-form-item>
      <el-form-item label="端口"><el-input-number v-model="connectionForm.port" :min="1" :max="65535" /></el-form-item>
      <el-form-item label="用户名"><el-input v-model="connectionForm.username" /></el-form-item>
      <el-form-item label="密码"><el-input v-model="connectionForm.password" type="password" show-password :placeholder="connectionForm.id ? '留空则保持原密码' : ''" /></el-form-item>
      <el-form-item label="默认数据库"><el-input v-model="connectionForm.defaultDatabase" /></el-form-item>
    </el-form>
    <template #footer><el-button @click="testForm">测试连接</el-button><el-button type="primary" @click="saveConnection">保存</el-button></template>
  </el-dialog>

  <el-dialog v-model="rowDialog" width="760px" class="data-editor-dialog" destroy-on-close>
    <template #header>
      <div class="editor-title">
        <div class="editor-icon">{{ rowMode === 'insert' ? '+' : '✎' }}</div>
        <div><strong>{{ rowMode === 'insert' ? '新增数据' : '编辑数据' }}</strong><small>{{ selectedDatabase }} · {{ selectedTable }}</small></div>
      </div>
    </template>
    <div class="editor-tip">
      {{ rowMode === 'insert' ? '填写需要插入的字段；可空字段默认使用 NULL。' : '修改字段值后保存，记录将通过主键精确更新。' }}
    </div>
    <div class="field-grid">
      <div v-for="column in tableColumns.filter(c => rowMode === 'edit' || !c.autoIncrement)" :key="column.name" class="field-card"
           :class="{ 'is-null': nullFields.includes(column.name), 'is-key': column.primaryKey }">
        <div class="field-head">
          <div><strong>{{ column.name }}</strong><span class="type-tag">{{ column.type }}{{ column.size ? `(${column.size})` : '' }}</span></div>
          <div class="field-badges"><span v-if="column.primaryKey">PK</span><span v-if="column.autoIncrement">AUTO</span></div>
        </div>
        <el-input v-model="rowForm[column.name]" :type="inputKind(column)" :rows="3"
                  :disabled="nullFields.includes(column.name)" clearable placeholder="输入字段值" />
        <div class="field-foot">
          <span>{{ column.nullable ? '允许为空' : '必填字段' }}<template v-if="column.defaultValue != null"> · 默认 {{ column.defaultValue }}</template></span>
          <el-checkbox v-if="column.nullable" :model-value="nullFields.includes(column.name)"
                       @change="toggleNull(column.name, $event)">NULL</el-checkbox>
        </div>
      </div>
    </div>
    <template #footer>
      <div class="editor-footer"><span>共 {{ tableColumns.length }} 个字段</span><div><el-button @click="rowDialog = false">取消</el-button><el-button type="primary" @click="saveRow">保存数据</el-button></div></div>
    </template>
  </el-dialog>

  <el-dialog v-model="batchDialog" title="批量修改数据" width="500px">
    <el-form label-width="90px">
      <el-form-item label="修改字段">
        <el-select v-model="batchField" filterable placeholder="选择字段" style="width: 100%">
          <el-option v-for="column in tableColumns" :key="column.name" :label="column.name" :value="column.name" />
        </el-select>
      </el-form-item>
      <el-form-item label="字段值"><el-input v-model="batchValue" clearable /></el-form-item>
    </el-form>
    <template #footer><el-button @click="batchDialog = false">取消</el-button><el-button type="primary" @click="batchUpdate">确认修改</el-button></template>
  </el-dialog>

  <el-dialog v-model="exportDialog" title="批量导出数据库对象" width="620px">
    <div class="export-summary"><strong>{{ selectedConnection?.name }}</strong><span>/</span><strong>{{ exportDatabase }}</strong></div>
    <el-form label-position="top">
      <el-form-item label="导出内容">
        <el-radio-group v-model="exportMode">
          <el-radio-button value="full-sql">表结构 + 表数据</el-radio-button>
          <el-radio-button value="structure-sql">仅表结构</el-radio-button>
          <el-radio-button value="insert-sql">仅 INSERT 数据</el-radio-button>
          <el-radio-button value="csv">CSV 数据</el-radio-button>
          <el-radio-button value="excel">Excel 数据</el-radio-button>
          <el-radio-button value="json">JSON 数据</el-radio-button>
        </el-radio-group>
      </el-form-item>
      <el-alert v-if="['csv', 'excel', 'json'].includes(exportMode)" title="每张表生成一个独立数据文件，所有文件合并下载为 ZIP；文件名为“格式-表名-时间戳”。" type="info" :closable="false" />
      <el-form-item label="选择数据表">
        <div class="export-selection">
          <div class="export-select-actions">
            <span>已选择 {{ exportTables.length }} 张表</span>
            <div><el-button link type="primary" @click="selectAllExportTables">全选</el-button><el-button link @click="exportTables = []">取消全选</el-button></div>
          </div>
          <el-checkbox-group v-model="exportTables" class="export-table-list">
            <el-checkbox v-for="table in (tables[tableKey(selectedConnection?.id || '', exportDatabase)] || []).filter(item => item.type === 'TABLE')"
                         :key="table.name" :value="table.name">{{ table.name }}</el-checkbox>
          </el-checkbox-group>
        </div>
      </el-form-item>
    </el-form>
    <template #footer><el-button @click="exportDialog = false">取消</el-button><el-button type="primary" :disabled="!exportTables.length" @click="batchExport">开始导出</el-button></template>
  </el-dialog>

  <el-dialog v-model="importDialog" title="导入表数据" width="620px">
    <div class="export-summary"><strong>{{ selectedConnection?.name }}</strong><span>/</span><strong>{{ selectedDatabase }}</strong></div>
    <el-alert title="支持 CSV、XLSX、JSON。文件第一行或对象字段名必须与目标表字段名称一致；导入采用事务，失败时整批回滚。" type="info" :closable="false" />
    <el-form label-position="top" class="codegen-form">
      <el-form-item label="目标数据表">
        <el-select v-model="importTable" filterable placeholder="选择导入目标表" style="width: 100%">
          <el-option v-for="table in (tables[tableKey(selectedConnection?.id || '', selectedDatabase)] || []).filter(item => item.type === 'TABLE')"
                     :key="table.name" :label="table.name" :value="table.name" />
        </el-select>
      </el-form-item>
      <el-form-item label="数据文件">
        <el-upload drag :auto-upload="false" :limit="1" accept=".csv,.xlsx,.json" :on-change="onImportFileChange" :on-remove="() => importFile = undefined" style="width: 100%">
          <div class="upload-symbol">DATA</div>
          <div class="el-upload__text">拖入 CSV、Excel 或 JSON 文件，或<em>点击选择</em></div>
          <template #tip><div class="el-upload__tip">CSV 使用 UTF-8 编码；Excel 第一行必须是字段表头；JSON 格式必须是对象数组。</div></template>
        </el-upload>
      </el-form-item>
    </el-form>
    <template #footer><el-button @click="importDialog = false">取消</el-button><el-button type="primary" :disabled="!importTable || !importFile" :loading="importing" @click="importTableData">开始导入</el-button></template>
  </el-dialog>

  <el-dialog v-model="codegenDialog" title="批量生成 CRUD 代码" width="720px">
    <div class="export-summary"><strong>{{ selectedConnection?.name }}</strong><span>/</span><strong>{{ selectedDatabase }}</strong></div>
    <el-alert title="生成 Spring Boot JDBC 三层 CRUD、Vue 3 页面和接入说明，下载结果为一个 ZIP 文件。" type="info" :closable="false" />
    <el-form label-position="top" class="codegen-form">
      <div class="codegen-grid">
        <el-form-item label="Java 基础包名"><el-input v-model="codegenForm.packageName" placeholder="com.example.app" /></el-form-item>
        <el-form-item label="模块名"><el-input v-model="codegenForm.moduleName" placeholder="system" /></el-form-item>
        <el-form-item label="移除表前缀"><el-input v-model="codegenForm.tablePrefix" placeholder="例如 sys_" /></el-form-item>
        <el-form-item label="作者"><el-input v-model="codegenForm.author" placeholder="可选" /></el-form-item>
      </div>
      <el-form-item label="选择数据表">
        <div class="export-selection">
          <div class="export-select-actions">
            <span>已选择 {{ codegenTables.length }} 张表</span>
            <div><el-button link type="primary" @click="selectAllCodegenTables">全选</el-button><el-button link @click="codegenTables = []">取消全选</el-button></div>
          </div>
          <el-checkbox-group v-model="codegenTables" class="export-table-list">
            <el-checkbox v-for="table in (tables[tableKey(selectedConnection?.id || '', selectedDatabase)] || []).filter(item => item.type === 'TABLE')"
                         :key="table.name" :value="table.name">{{ table.name }}</el-checkbox>
          </el-checkbox-group>
        </div>
      </el-form-item>
    </el-form>
    <template #footer><el-button @click="codegenDialog = false">取消</el-button><el-button type="primary" :disabled="!codegenTables.length" @click="generateCode">生成并下载 ZIP</el-button></template>
  </el-dialog>

  <el-dialog v-model="backupDialog" title="连接级备份与恢复" width="680px">
    <div class="backup-connection">
      <span class="status online"></span>
      <div><strong>{{ selectedConnection?.name }}</strong><small>{{ selectedConnection?.host }}:{{ selectedConnection?.port }}</small></div>
    </div>
    <div class="backup-section">
      <div>
        <strong>导出整个连接备份</strong>
        <p>备份该连接下所有业务数据库的表结构、表数据和视图。MySQL 系统数据库不会包含在备份中。</p>
      </div>
      <el-button type="primary" :loading="backingUp" @click="downloadConnectionBackup">导出备份 SQL</el-button>
    </div>
    <el-divider />
    <div class="restore-title"><strong>拖入备份文件恢复覆盖</strong><el-tag type="danger" effect="light">高风险操作</el-tag></div>
    <p class="restore-warning">恢复时将执行备份中的 DROP、CREATE 和 INSERT 语句，会覆盖同名数据库表中的现有数据。请确认已保留当前环境的重要数据。</p>
    <el-upload drag :auto-upload="false" :limit="1" accept=".sql" :on-change="onRestoreFileChange" :on-remove="() => restoreFile = undefined">
      <div class="upload-symbol">SQL</div>
      <div class="el-upload__text">将 `.sql` 备份文件拖到此处，或<em>点击选择文件</em></div>
      <template #tip><div class="el-upload__tip">最大文件大小 512MB，只允许 My DB App 生成的 SQL 备份格式。</div></template>
    </el-upload>
    <template #footer>
      <el-button @click="backupDialog = false">关闭</el-button>
      <el-button type="danger" :disabled="!restoreFile" :loading="restoring" @click="restoreConnectionBackup">覆盖恢复备份</el-button>
    </template>
  </el-dialog>
</template>
