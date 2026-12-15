<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { BarChartOutlined, DownloadOutlined, SearchOutlined } from '@ant-design/icons-vue'
import { message } from 'ant-design-vue'
import { listCourses } from '../../api/course'
import { adminModifyGrade, adminQueryGrades, exportGradesXlsx } from '../../api/grade'

/**
 * 成绩管理查询(E-10,FR-GRD-02/03):班级/课程/学期/关键字/状态组合查询、
 * 已发布成绩修改(原因 ≥5 字,前后值确认)、成绩单导出(需先按课程过滤)。
 * E-16 走查拍板:空教室同款热更新——选项类(学期/课程/状态)选定即自动查询收窄,
 * 文本类(班级/学号姓名)300ms 防抖自动查询;查询按钮保留为手动强制刷新。
 */
const router = useRouter()

const loading = ref(false)
const exporting = ref(false)
const rows = ref([])
const filters = reactive({
  className: '',
  semester: '',
  keyword: '',
  status: '',
  courseId: '',
})

// 课程/学期下拉选项(与统计页同源,管理员可见全部课程)
const courseOptions = ref([])
const semesterOptions = ref([])
const selectOptions = computed(() => courseOptions.value.map((c) => ({
  value: c.id,
  label: `${c.courseNo} ${c.name}(${c.semester})`,
})))
const pagination = reactive({
  current: 1,
  pageSize: 10,
  total: 0,
  showSizeChanger: true,
  showTotal: (total) => `共 ${total} 条`,
})

const STATUS_OPTIONS = ['待录入', '已录入', '缺考', '缓考'].map((s) => ({ value: s, label: s }))
const STATUS_COLORS = { 已录入: 'green', 缺考: 'orange', 缓考: 'blue', 待录入: 'default' }

const columns = [
  { title: '学号', dataIndex: 'studentNo', width: 120 },
  { title: '姓名', dataIndex: 'studentName', width: 90 },
  { title: '班级', dataIndex: 'className', width: 100 },
  { title: '课程', dataIndex: 'courseName', width: 140 },
  { title: '学期', dataIndex: 'semester', width: 110 },
  { title: '成绩', dataIndex: 'score', width: 80 },
  { title: '绩点', dataIndex: 'gradePoint', width: 80 },
  { title: '状态', dataIndex: 'status', width: 90 },
  { title: '发布时间', dataIndex: 'publishedAt', width: 160 },
  { title: '操作', key: 'action', width: 120 },
]

// 修改弹窗
const modifyOpen = ref(false)
const modifySaving = ref(false)
const modifyTarget = ref(null)
const modifyForm = reactive({ mode: 'score', score: null, status: '', reason: '' })

onMounted(async () => {
  fetchData()
  courseOptions.value = await listCourses({ page: 1, size: 100 })
    .then((data) => data.items || [])
    .catch(() => [])
  semesterOptions.value = [...new Set(courseOptions.value
    .map((c) => c.semester).filter(Boolean))]
    .sort()
    .map((s) => ({ value: s, label: s }))
})

// 热更新:选项类选定即查(清空同样触发);文本类 300ms 防抖(watch 须声明在 reactive 之后)
let debounceTimer = null
watch(() => [filters.semester, filters.courseId, filters.status], () => search())
watch(() => [filters.className, filters.keyword], () => {
  clearTimeout(debounceTimer)
  debounceTimer = setTimeout(search, 300)
})

async function fetchData() {
  loading.value = true
  try {
    const params = { page: pagination.current, size: pagination.pageSize }
    for (const key of ['className', 'semester', 'keyword', 'status', 'courseId']) {
      if (String(filters[key]).trim()) {
        params[key] = String(filters[key]).trim()
      }
    }
    const data = await adminQueryGrades(params)
    rows.value = data.items || []
    pagination.total = data.total || 0
  } catch {
    // 错误提示由 axios 拦截器统一处理
  } finally {
    loading.value = false
  }
}

function search() {
  pagination.current = 1
  fetchData()
}

function handleTableChange(page) {
  pagination.current = page.current
  pagination.pageSize = page.pageSize
  fetchData()
}

function openModify(record) {
  if (!record.publishedAt) {
    message.info('未发布成绩由教师通过批量保存修改')
    return
  }
  modifyTarget.value = record
  modifyForm.mode = 'score'
  modifyForm.score = record.score
  modifyForm.status = ''
  modifyForm.reason = ''
  modifyOpen.value = true
}

async function submitModify() {
  if (modifyForm.reason.trim().length < 5) {
    message.warning('修改原因须不少于 5 字')
    return
  }
  const payload = {
    reason: modifyForm.reason.trim(),
    updatedAt: modifyTarget.value.updatedAt,
  }
  if (modifyForm.mode === 'absent') {
    payload.status = '缺考'
  } else if (modifyForm.mode === 'deferred') {
    payload.status = '缓考'
  } else if (modifyForm.score !== null && modifyForm.score !== undefined) {
    payload.score = modifyForm.score
  } else {
    message.warning('请填写新成绩或选择缺考/缓考标记')
    return
  }
  modifySaving.value = true
  try {
    const result = await adminModifyGrade(modifyTarget.value.gradeId, payload)
    message.success(
      `已修改:原成绩 ${result.oldScore ?? '-'} → 新成绩 ${result.newScore ?? '-'},新绩点 ${result.gradePoint ?? '-'}`,
    )
    modifyOpen.value = false
    fetchData()
  } catch {
    // 6004 版本冲突等提示由拦截器给出
  } finally {
    modifySaving.value = false
  }
}

async function onExport() {
  if (!String(filters.courseId).trim()) {
    message.warning('导出按课程进行,请先选择课程过滤条件')
    return
  }
  exporting.value = true
  try {
    await exportGradesXlsx(String(filters.courseId).trim(), filters.courseId)
    message.success('成绩单已导出')
  } catch {
    // 错误提示由 axios 拦截器统一处理
  } finally {
    exporting.value = false
  }
}

function goStatistics() {
  if (!String(filters.courseId).trim()) {
    message.warning('统计按课程进行,请先选择课程过滤条件')
    return
  }
  router.push({
    path: '/admin/grade-statistics',
    query: { courseId: String(filters.courseId).trim(), semester: String(filters.semester).trim() },
  })
}
</script>

<template>
  <div>
    <div class="toolbar">
      <a-input v-model:value="filters.className" placeholder="班级(模糊)" style="width: 130px" allow-clear />
      <a-select
        v-model:value="filters.semester"
        :options="semesterOptions"
        placeholder="学期"
        style="width: 150px"
        allow-clear
        show-search
        option-filter-prop="label"
      />
      <a-select
        v-model:value="filters.courseId"
        :options="selectOptions"
        placeholder="课程"
        style="width: 260px"
        allow-clear
        show-search
        option-filter-prop="label"
      />
      <a-input v-model:value="filters.keyword" placeholder="学号/姓名" style="width: 130px" allow-clear @press-enter="search" />
      <a-select
        v-model:value="filters.status"
        placeholder="状态"
        style="width: 110px"
        allow-clear
        :options="STATUS_OPTIONS"
      />
      <a-button type="primary" @click="search">
        <template #icon><SearchOutlined /></template>
        查询
      </a-button>
      <span class="hint">筛选选定即自动查询收窄,按钮为手动刷新</span>
      <div class="spacer" />
      <a-button @click="goStatistics">
        <template #icon><BarChartOutlined /></template>
        统计
      </a-button>
      <a-button :loading="exporting" @click="onExport">
        <template #icon><DownloadOutlined /></template>
        导出成绩单
      </a-button>
    </div>

    <a-table
      :columns="columns"
      :data-source="rows"
      :loading="loading"
      row-key="gradeId"
      :pagination="pagination"
      @change="handleTableChange"
      size="middle"
      :sticky="{ offsetHeader: 112 }"
    >
      <template #emptyText>暂无成绩记录</template>
      <template #bodyCell="{ column, record }">
        <template v-if="column.dataIndex === 'score'">
          {{ record.score ?? '-' }}
        </template>
        <template v-else-if="column.dataIndex === 'gradePoint'">
          {{ record.gradePoint ?? '-' }}
        </template>
        <template v-else-if="column.dataIndex === 'status'">
          <a-tag :color="STATUS_COLORS[record.status] || 'default'">{{ record.status }}</a-tag>
        </template>
        <template v-else-if="column.key === 'action'">
          <a-button
            size="small"
            type="link"
            :disabled="!record.publishedAt"
            @click="openModify(record)"
          >
            修改
          </a-button>
        </template>
      </template>
    </a-table>

    <a-modal
      v-model:open="modifyOpen"
      title="修改已发布成绩"
      :confirm-loading="modifySaving"
      @ok="submitModify"
      ok-text="确认修改"
    >
      <a-descriptions v-if="modifyTarget" :column="2" size="small" style="margin-bottom: 12px">
        <a-descriptions-item label="学生">
          {{ modifyTarget.studentNo }} {{ modifyTarget.studentName }}
        </a-descriptions-item>
        <a-descriptions-item label="课程">{{ modifyTarget.courseName }}</a-descriptions-item>
        <a-descriptions-item label="当前成绩">
          {{ modifyTarget.score ?? '缺考/缓考' }}
        </a-descriptions-item>
        <a-descriptions-item label="当前绩点">{{ modifyTarget.gradePoint ?? '-' }}</a-descriptions-item>
      </a-descriptions>
      <a-radio-group v-model:value="modifyForm.mode" style="margin-bottom: 12px">
        <a-radio-button value="score">改分</a-radio-button>
        <a-radio-button value="absent">标记缺考</a-radio-button>
        <a-radio-button value="deferred">标记缓考</a-radio-button>
      </a-radio-group>
      <a-input-number
        v-if="modifyForm.mode === 'score'"
        v-model:value="modifyForm.score"
        :min="0"
        :max="100"
        :step="0.1"
        style="width: 100%; margin-bottom: 12px"
        placeholder="新成绩 0~100"
      />
      <a-textarea
        v-model:value="modifyForm.reason"
        :rows="3"
        maxlength="200"
        placeholder="修改原因(必填,不少于 5 字),将写入留痕与审计"
        style="margin-bottom: 8px"
      />
      <div class="hint">修改将写入 grade_change_log 留痕(前后成绩、原因、操作人)并记录审计日志。</div>
    </a-modal>
  </div>
</template>

<style scoped>
.toolbar {
  display: flex;
  gap: 8px;
  margin-bottom: 16px;
  align-items: center;
  flex-wrap: wrap;
}

.spacer {
  flex: 1;
}

.hint {
  color: rgba(0, 0, 0, 0.45);
  font-size: 12px;
}
</style>
