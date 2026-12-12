<template>
  <a-card title="审计日志" sub-title="操作埋点只读记录(仅管理员)">
    <a-space style="margin-bottom: 12px" wrap>
      <a-select v-model:value="query.action" :options="actionOptions" placeholder="动作,如 登录" style="width: 220px" allowClear show-search option-filter-prop="label" @change="search" />
      <a-select v-model:value="query.objectType" :options="objectTypeOptions" placeholder="对象类型,如 学生" style="width: 180px" allowClear @change="search" />
      <a-button type="primary" @click="search">查询</a-button>
      <a-button @click="reset">重置</a-button>
    </a-space>
    <a-table
      :columns="columns"
      :data-source="data.items"
      :loading="loading"
      row-key="id"
      :pagination="pagination"
      @change="onTableChange"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'action'">
          <span>{{ actionLabel(record.action) }}</span>
          <span v-if="record.objectId" class="object-id">#{{ record.objectId }}</span>
        </template>
        <template v-else-if="column.key === 'objectType'">{{ objectTypeLabel(record.objectType) }}</template>
        <template v-else-if="column.key === 'result'">
          <a-tag :color="record.result === 'SUCCESS' ? 'green' : 'red'">{{ resultLabel(record.result) }}</a-tag>
        </template>
        <template v-else-if="column.key === 'operatedAt'">{{ formatTime(record.operatedAt) }}</template>
        <template v-else-if="column.key === 'detail'">
          <span class="detail-cell">{{ record.detail || '-' }}</span>
        </template>
      </template>
    </a-table>
  </a-card>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { listAuditLogs } from '../../api/audit'

const columns = [
  { title: 'ID', dataIndex: 'id', width: 80 },
  { title: '动作', key: 'action', width: 220 },
  { title: '对象类型', key: 'objectType', width: 140 },
  { title: '结果', key: 'result', width: 100 },
  { title: '操作人', dataIndex: 'operatorId', width: 90 },
  { title: 'IP', dataIndex: 'ip', width: 130 },
  { title: '明细', key: 'detail', ellipsis: true },
  { title: '操作时间', key: 'operatedAt', width: 170 },
]

// @Audited 埋点动作代码 → 中文简洁描述(2026-12-12 拍板);未登记代码兜底显示原码
// 含 AuthService 程序化埋点(LOGIN/LOGOUT/LOGIN_FAIL/PASSWORD_CHANGE)与 MajorBackfillService(STUDENT_MAJOR_BACKFILL)
const ACTION_LABELS = {
  LOGIN: '登录',
  LOGOUT: '退出登录',
  LOGIN_FAIL: '登录失败',
  PASSWORD_CHANGE: '修改密码',
  PASSWORD_RESET: '重置密码',
  ACCOUNT_CREATE: '新建账号',
  ACCOUNT_STATUS_CHANGE: '账号状态变更',
  STUDENT_MAJOR_BACKFILL: '学生专业回填',
  COLLEGE_CREATE: '新建学院',
  COLLEGE_UPDATE: '修改学院',
  COLLEGE_DELETE: '删除学院',
  MAJOR_CREATE: '新建专业',
  MAJOR_UPDATE: '修改专业',
  MAJOR_DELETE: '删除专业',
  SEMESTER_CREATE: '新建学期',
  SEMESTER_UPDATE: '修改学期',
  SEMESTER_DELETE: '删除学期',
  SEMESTER_CONFIG_CREATE: '新建学期配置',
  SEMESTER_CONFIG_UPDATE: '修改学期配置',
  SEMESTER_CONFIG_DELETE: '删除学期配置',
  COURSE_CREATE: '新建课程',
  COURSE_UPDATE: '修改课程',
  COURSE_STATUS_CHANGE: '课程状态变更',
  COURSE_RECOUNT: '课程人数重算',
  VENUE_CREATE: '新建场地',
  VENUE_UPDATE: '修改场地',
  VENUE_STATUS_CHANGE: '场地状态变更',
  VENUE_DELETE: '删除场地',
  SCHEDULE_CREATE: '新建排课',
  SCHEDULE_UPDATE: '修改排课',
  SCHEDULE_DELETE: '删除排课',
  ENROLLMENT_EXPORT: '导出选课名单',
  GRADE_PUBLISH: '发布成绩',
  GRADE_ADMIN_MODIFY: '管理员修改成绩',
  GRADE_ADMIN_QUERY: '管理员查询成绩',
  GRADE_EXPORT: '导出成绩',
  GRADE_RATIO_SET: '设置成绩比例',
  STUDENT_CREATE: '新建学生',
  STUDENT_UPDATE: '修改学生',
  STUDENT_IMPORT: '导入学生',
  STUDENT_STATUS_CHANGE: '学籍状态变更',
  TEACHER_CREATE: '新建教师',
  TEACHER_UPDATE: '修改教师',
  TEACHER_STATUS_CHANGE: '教师状态变更',
  TEACHER_QUALIFICATION_UPDATE: '修改教师资质',
}

// 对象类型代码 → 中文
const OBJECT_TYPE_LABELS = {
  USER_ACCOUNT: '账号',
  STUDENT: '学生',
  TEACHER: '教师',
  COURSE: '课程',
  VENUE: '场地',
  SCHEDULE: '排课',
  GRADE: '成绩',
  GRADE_RATIO: '成绩比例',
  SEMESTER: '学期',
  SEMESTER_CONFIG: '学期配置',
  COLLEGE: '学院',
  MAJOR: '专业',
}

// 筛选下拉选项:label 中文,value 仍传动作代码(后端按代码过滤)
const actionOptions = Object.entries(ACTION_LABELS)
  .map(([value, label]) => ({ value, label }))
const objectTypeOptions = Object.entries(OBJECT_TYPE_LABELS)
  .map(([value, label]) => ({ value, label }))

function actionLabel(a) { return ACTION_LABELS[a] || a }
function objectTypeLabel(t) { return t ? (OBJECT_TYPE_LABELS[t] || t) : '-' }
function resultLabel(r) { return r === 'SUCCESS' ? '成功' : '失败' }

const query = reactive({ action: '', objectType: '', page: 1, size: 20 })
const data = ref({ items: [], total: 0, page: 1, size: 20 })
const loading = ref(false)

const pagination = computed(() => ({
  current: data.value.page,
  pageSize: data.value.size,
  total: data.value.total,
  showSizeChanger: false,
}))

function formatTime(v) { return v ? String(v).replace('T', ' ').slice(0, 19) : '-' }

async function load() {
  loading.value = true
  try {
    const params = { page: query.page, size: query.size }
    if (query.action) params.action = query.action
    if (query.objectType) params.objectType = query.objectType
    data.value = await listAuditLogs(params)
  } catch {
    // 统一拦截器已提示
  } finally {
    loading.value = false
  }
}

function search() {
  query.page = 1
  load()
}

function reset() {
  query.action = ''
  query.objectType = ''
  query.page = 1
  load()
}

function onTableChange(pag) {
  query.page = pag.current
  load()
}

onMounted(load)
</script>

<style scoped>
.detail-cell {
  white-space: normal;
  word-break: break-all;
  font-size: 12px;
  color: #555;
}
.object-id {
  margin-left: 4px;
  font-size: 12px;
  color: #999;
}
</style>
