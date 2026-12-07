<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { BarChartOutlined, SendOutlined, SaveOutlined } from '@ant-design/icons-vue'
import { message, Modal } from 'ant-design-vue'
import { listTeachingCourses } from '../../api/course'
import { listGradeRoster, publishGrades, saveGradesBatch } from '../../api/grade'

/**
 * 成绩录入(E-10,FR-GRD-01):课程切换、名单、逐个录入(0~100,失焦格式化一位小数)、
 * 缺考/缓考标记、Excel 批量粘贴(学号+成绩)、保存草稿(≤100 条/批)、发布二次确认(汇总弹窗)。
 * 已发布成绩只读;updatedAt 版本随名单回传,保存后刷新。
 */
const router = useRouter()

const courses = ref([])
const courseId = ref('')
const courseLabel = ref('')
const loading = ref(false)
const saving = ref(false)
const publishing = ref(false)
const rows = ref([])

/** 未保存的修改:gradeId → { score, status, updatedAt } */
const edits = reactive(new Map())
const pasteOpen = ref(false)
const pasteText = ref('')
const pasteUnmatched = ref([])

const STATUS_OPTIONS = [
  { label: '缺考', value: '缺考' },
  { label: '缓考', value: '缓考' },
]

const columns = [
  { title: '学号', dataIndex: 'studentNo', width: 130 },
  { title: '姓名', dataIndex: 'studentName', width: 100 },
  { title: '班级', dataIndex: 'className', width: 110 },
  { title: '成绩(0~100)', key: 'score', width: 150 },
  { title: '状态标记', key: 'mark', width: 150 },
  { title: '当前状态', dataIndex: 'status', width: 100 },
  { title: '绩点', dataIndex: 'gradePoint', width: 80 },
  { title: '发布状态', key: 'published', width: 100 },
]

const allPublished = computed(
  () => rows.value.length > 0 && rows.value.every((row) => row.published),
)
const changedCount = computed(() => edits.size)

const publishSummary = computed(() => {
  const applied = appliedRows()
  return {
    pending: applied.filter((row) => !row.gradeId || row.status === '待录入').length,
    absent: applied.filter((row) => row.status === '缺考').length,
    deferred: applied.filter((row) => row.status === '缓考').length,
    total: applied.length,
  }
})

onMounted(async () => {
  courses.value = await listTeachingCourses({ page: 1, size: 100 })
    .then((data) => data.items || [])
    .catch(() => [])
  if (courses.value.length > 0) {
    selectCourse(courses.value[0].id)
  }
})

function selectCourse(id) {
  courseId.value = id
  const course = courses.value.find((item) => String(item.id) === String(id))
  courseLabel.value = course ? `${course.courseNo} ${course.name}(${course.semester})` : ''
  edits.clear()
  fetchRoster()
}

async function fetchRoster() {
  if (!courseId.value) {
    rows.value = []
    return
  }
  loading.value = true
  try {
    const data = await listGradeRoster(courseId.value, { page: 1, size: 100 })
    rows.value = data.items || []
    if ((data.total || 0) > 100) {
      message.info('名单超过 100 人,当前仅展示前 100 条,请用学号筛选定位学生')
    }
  } catch {
    // 错误提示由 axios 拦截器统一处理
  } finally {
    loading.value = false
  }
}

/** 应用本地修改后的视图行,供表格与发布汇总使用 */
function appliedRows() {
  return rows.value.map((row) => {
    const edit = edits.get(row.gradeId)
    if (!edit) {
      return row
    }
    return {
      ...row,
      score: edit.status === '缺考' || edit.status === '缓考' ? null : edit.score,
      status: edit.status || row.status,
    }
  })
}

function onScoreChange(row, value) {
  if (row.published) {
    return
  }
  edits.set(row.gradeId, {
    score: value,
    status: null,
    updatedAt: row.updatedAt,
  })
}

function onScoreBlur(row) {
  const edit = edits.get(row.gradeId)
  if (!edit || edit.score === null || edit.score === undefined) {
    return
  }
  // 失焦后格式化一位小数(任务书 5.2)
  edit.score = Number(Number(edit.score).toFixed(1))
}

function markStatus(row, status) {
  if (row.published) {
    return
  }
  const current = edits.get(row.gradeId)
  if (current && current.status === status) {
    // 再次点击取消标记,恢复按分数录入
    edits.set(row.gradeId, { score: current.score, status: null, updatedAt: row.updatedAt })
    return
  }
  edits.set(row.gradeId, { score: null, status, updatedAt: row.updatedAt })
}

function markOf(row) {
  const edit = edits.get(row.gradeId)
  if (!edit) {
    return null
  }
  return edit.status === '缺考' || edit.status === '缓考' ? edit.status : null
}

function openPaste() {
  pasteText.value = ''
  pasteUnmatched.value = []
  pasteOpen.value = true
}

/** 批量粘贴:每行"学号 成绩",按学号匹配名单;未匹配行高亮且不提交(任务书 5.2) */
function applyPaste() {
  const byNo = new Map(rows.value.map((row) => [row.studentNo, row]))
  const unmatched = []
  let applied = 0
  for (const line of pasteText.value.split(/\r?\n/)) {
    const trimmed = line.trim()
    if (!trimmed) {
      continue
    }
    const match = trimmed.match(/^(\S+)\s+(\d+(?:\.\d+)?)$/)
    if (!match) {
      unmatched.push(trimmed)
      continue
    }
    const row = byNo.get(match[1])
    const score = Number(match[2])
    if (!row || row.published || Number.isNaN(score) || score < 0 || score > 100) {
      unmatched.push(trimmed)
      continue
    }
    edits.set(row.gradeId, { score, status: null, updatedAt: row.updatedAt })
    applied++
  }
  pasteUnmatched.value = unmatched
  if (applied > 0) {
    message.success(`已匹配 ${applied} 条,未匹配 ${unmatched.length} 条(未匹配不提交)`)
  } else {
    message.warning('没有可应用的行,请检查"学号 成绩"格式')
  }
}

async function saveDraft() {
  if (changedCount.value === 0) {
    message.info('没有待保存的修改')
    return
  }
  saving.value = true
  try {
    const items = [...edits.entries()].map(([gradeId, edit]) => ({
      gradeId,
      score: edit.score ?? null,
      status: edit.status || undefined,
      updatedAt: edit.updatedAt,
    }))
    // 单次不超过 100 条,超出自动分批顺序提交;每批成功即移除草稿,失败后仅重试剩余部分
    for (let start = 0; start < items.length; start += 100) {
      const batch = items.slice(start, start + 100)
      await saveGradesBatch(courseId.value, batch)
      batch.forEach((item) => edits.delete(item.gradeId))
    }
    edits.clear()
    message.success('草稿已保存')
    fetchRoster()
  } catch {
    // 失败整批回滚,提示由拦截器给出;刷新名单恢复最新 updatedAt 并对齐剩余草稿,重试不再报 6004
    await fetchRoster()
    rows.value.forEach((row) => {
      const edit = edits.get(row.gradeId)
      if (edit) {
        edit.updatedAt = row.updatedAt
      }
    })
  } finally {
    saving.value = false
  }
}

function confirmPublish() {
  const summary = publishSummary.value
  Modal.confirm({
    title: '确认发布成绩?',
    content: `共 ${summary.total} 条名单;未录入 ${summary.pending} 人、缺考 ${summary.absent} 人、缓考 ${summary.deferred} 人。未录入人数必须为 0 才能发布,发布后教师端转为只读。`,
    okText: '发布',
    cancelText: '取消',
    onOk: doPublish,
  })
}

async function doPublish() {
  publishing.value = true
  try {
    await publishGrades(courseId.value)
    message.success('发布成功,学生已可见')
    fetchRoster()
  } catch {
    // 6003/6008 等提示由拦截器给出
  } finally {
    publishing.value = false
  }
}

function goStatistics() {
  const course = courses.value.find((item) => String(item.id) === String(courseId.value))
  router.push({
    path: '/admin/grade-statistics',
    query: {
      courseId: courseId.value,
      semester: course ? course.semester : '',
    },
  })
}
</script>

<template>
  <div>
    <div class="toolbar">
      <a-select
        v-model:value="courseId"
        style="width: 320px"
        placeholder="选择任教课程"
        :options="courses.map((c) => ({ value: c.id, label: `${c.courseNo} ${c.name}(${c.semester})` }))"
        @change="selectCourse"
      />
      <span class="course-label">{{ courseLabel }}</span>
      <div class="spacer" />
      <a-button @click="goStatistics">
        <template #icon><BarChartOutlined /></template>
        课程统计
      </a-button>
      <a-button :disabled="!courseId" @click="openPaste">批量粘贴</a-button>
      <a-button
        type="primary"
        :loading="saving"
        :disabled="!courseId || changedCount === 0 || allPublished"
        @click="saveDraft"
      >
        <template #icon><SaveOutlined /></template>
        保存草稿({{ changedCount }})
      </a-button>
      <a-button
        type="primary"
        danger
        :loading="publishing"
        :disabled="!courseId || allPublished"
        @click="confirmPublish"
      >
        <template #icon><SendOutlined /></template>
        发布
      </a-button>
    </div>

    <a-alert
      v-if="courseId && allPublished"
      type="success"
      show-icon
      message="该课程成绩已发布,教师端只读;如需修改请联系管理员。"
      style="margin-bottom: 12px"
    />

    <a-table
      :columns="columns"
      :data-source="appliedRows()"
      :loading="loading"
      row-key="gradeId"
      :pagination="{ pageSize: 50, showTotal: (total) => `共 ${total} 人` }"
      size="middle"
    >
      <template #emptyText>
        {{ courseId ? '暂无学生选课' : '请先选择课程' }}
      </template>
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'score'">
          <a-input-number
            v-if="!record.published"
            :value="edits.get(record.gradeId)?.score ?? record.score"
            :min="0"
            :max="100"
            :step="0.1"
            style="width: 120px"
            @change="(value) => onScoreChange(record, value)"
            @blur="() => onScoreBlur(record)"
          />
          <span v-else>{{ record.score ?? '-' }}</span>
        </template>
        <template v-else-if="column.key === 'mark'">
          <template v-if="!record.published">
            <a-tag
              v-for="option in STATUS_OPTIONS"
              :key="option.value"
              :color="markOf(record) === option.value ? 'orange' : 'default'"
              style="cursor: pointer"
              @click="markStatus(record, option.value)"
            >
              {{ option.label }}
            </a-tag>
          </template>
          <span v-else>-</span>
        </template>
        <template v-else-if="column.key === 'published'">
          <a-tag :color="record.published ? 'green' : 'default'">
            {{ record.published ? '已发布' : '未发布' }}
          </a-tag>
        </template>
      </template>
    </a-table>

    <a-modal
      v-model:open="pasteOpen"
      title="批量粘贴(从 Excel 复制:学号 成绩)"
      @ok="applyPaste"
      ok-text="应用"
    >
      <a-textarea
        v-model:value="pasteText"
        :rows="10"
        placeholder="每行一条:学号 成绩&#10;例如:3248950001 88.5"
      />
      <a-alert
        v-if="pasteUnmatched.length > 0"
        type="warning"
        show-icon
        message="以下行未匹配或非法,未应用:"
        style="margin-top: 12px"
      >
        <template #description>
          <div v-for="line in pasteUnmatched" :key="line" class="unmatched-line">{{ line }}</div>
        </template>
      </a-alert>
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

.course-label {
  color: rgba(0, 0, 0, 0.45);
}

.unmatched-line {
  color: #d46b08;
  font-family: monospace;
}
</style>
