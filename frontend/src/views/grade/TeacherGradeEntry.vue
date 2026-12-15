<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { BarChartOutlined, DownloadOutlined, SendOutlined, SaveOutlined } from '@ant-design/icons-vue'
import { message, Modal } from 'ant-design-vue'
import { listTeachingCourses } from '../../api/course'
import {
  getEffectiveRatio,
  listGradeRoster,
  publishGrades,
  saveGradesBatch,
  setCourseRatio,
} from '../../api/grade'

/**
 * 成绩录入(E-10,FR-GRD-01;E-14 分项扩展):课程切换、名单、单列总分或四分项录入
 * (作业/平时/实验/期末,0~100,失焦格式化一位小数)、缺考/缓考标记、Excel 批量粘贴
 * (学号+成绩 或 学号+四分项)、保存草稿(≤100 条/批)、发布二次确认(汇总弹窗)。
 * 成绩比例弹窗对接 E-11 端点:编辑期间按草稿比例实时预览加权总评;已发布成绩只读,比例锁定。
 */
const router = useRouter()

const courses = ref([])
const courseId = ref('')
const courseLabel = ref('')
const loading = ref(false)
const saving = ref(false)
const publishing = ref(false)
const rows = ref([])

/** 未保存的修改:gradeId → { score, status, homeworkScore, routineScore, experimentScore, finalScore, updatedAt } */
const edits = reactive(new Map())
const pasteOpen = ref(false)
const pasteText = ref('')
const pasteUnmatched = ref([])

// ---- E-14 分项与比例 ----
/** 分项字段名(与 GradeRosterItemDto/BatchGradeItem 契约一致) */
const COMPONENT_FIELDS = ['homeworkScore', 'routineScore', 'experimentScore', 'finalScore']
/** 课程生效比例(E-11 契约),null 表示尚未加载;locked=true 发布后不可改(6010) */
const ratioView = ref(null)
const ratioOpen = ref(false)
const ratioSaving = ref(false)
/** 比例弹窗草稿;弹窗打开期间主表格总评列按此实时预览 */
const ratioDraft = reactive({
  homeworkWeight: null,
  routineWeight: null,
  experimentWeight: null,
  finalWeight: null,
})

const STATUS_OPTIONS = [
  { label: '缺考', value: '缺考' },
  { label: '缓考', value: '缓考' },
]

const columns = [
  { title: '学号', dataIndex: 'studentNo', width: 120 },
  { title: '姓名', dataIndex: 'studentName', width: 90 },
  { title: '班级', dataIndex: 'className', width: 100 },
  { title: '作业', key: 'homeworkScore', width: 100 },
  { title: '平时', key: 'routineScore', width: 100 },
  { title: '实验', key: 'experimentScore', width: 100 },
  { title: '期末', key: 'finalScore', width: 100 },
  { title: '总评(预览)', key: 'score', width: 110 },
  { title: '状态标记', key: 'mark', width: 130 },
  { title: '当前状态', dataIndex: 'status', width: 90 },
  { title: '绩点', dataIndex: 'gradePoint', width: 70 },
  { title: '发布状态', key: 'published', width: 90 },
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
  // 课程生效比例(E-11):分项加权预览与比例弹窗依赖;失败静默(名单仍可单列总分录入)
  ratioView.value = await getEffectiveRatio(courseId.value).catch(() => null)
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

/** 行当前生效的分项值:编辑草稿优先,否则已保存值 */
function componentOf(row, field) {
  const edit = edits.get(row.gradeId)
  if (edit && edit[field] !== undefined) {
    return edit[field] ?? null
  }
  return row[field] ?? null
}

/** 行是否处于分项编辑模式(草稿中任一分项非空) */
function isComponentEditing(row) {
  const edit = edits.get(row.gradeId)
  return !!edit && COMPONENT_FIELDS.some((f) => edit[f] !== null && edit[f] !== undefined)
}

/** 预览用权重:比例弹窗打开时用草稿(实时预览),否则用课程生效比例 */
const previewWeights = computed(() => {
  if (ratioOpen.value) {
    return ratioDraft
  }
  return (
    ratioView.value || { homeworkWeight: 0, routineWeight: 0, experimentWeight: 0, finalWeight: 0 }
  )
})

/**
 * 加权总评预览(E-14):与后端 resolveComponentScore 同口径 ——
 * Σ(分项×权重)/100 先保留两位 HALF_UP,再四舍五入取整;四项未填全返回 null。
 */
function weightedPreview(row) {
  const values = COMPONENT_FIELDS.map((f) => componentOf(row, f))
  if (values.some((v) => v === null || v === undefined || v === '')) {
    return null
  }
  const w = previewWeights.value
  const sum =
    values[0] * Number(w.homeworkWeight || 0) +
    values[1] * Number(w.routineWeight || 0) +
    values[2] * Number(w.experimentWeight || 0) +
    values[3] * Number(w.finalWeight || 0)
  return Math.round(Math.round((sum / 100) * 100) / 100)
}

/** 应用本地修改后的视图行,供表格与发布汇总使用;score 为总评列显示值(分项模式为实时预览) */
function appliedRows() {
  return rows.value.map((row) => {
    const edit = edits.get(row.gradeId)
    if (!edit) {
      return row
    }
    const marked = edit.status === '缺考' || edit.status === '缓考'
    let score
    if (marked) {
      score = null
    } else if (isComponentEditing(row)) {
      score = weightedPreview(row)
    } else {
      score = edit.score ?? row.score
    }
    return { ...row, score, status: edit.status || row.status }
  })
}

function onScoreChange(row, value) {
  if (row.published) {
    return
  }
  // 单列总分模式与分项互斥:录入总评即清空分项草稿(后端 clearComponents 同口径)
  edits.set(row.gradeId, {
    score: value,
    status: null,
    homeworkScore: null,
    routineScore: null,
    experimentScore: null,
    finalScore: null,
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

/** 分项录入(E-14):任一分项填写即进入分项模式,清除缺考/缓考标记与单列总分 */
function onComponentChange(row, field, value) {
  if (row.published) {
    return
  }
  const current = edits.get(row.gradeId)
  const next = {
    score: null,
    status: null,
    homeworkScore: null,
    routineScore: null,
    experimentScore: null,
    finalScore: null,
    updatedAt: row.updatedAt,
  }
  if (current) {
    COMPONENT_FIELDS.forEach((f) => {
      next[f] = current[f] ?? null
    })
  }
  next[field] = value
  edits.set(row.gradeId, next)
}

function onComponentBlur(row, field) {
  const edit = edits.get(row.gradeId)
  const value = edit ? edit[field] : null
  if (value === null || value === undefined) {
    return
  }
  // 失焦后格式化一位小数(任务书 5.2)
  edit[field] = Number(Number(value).toFixed(1))
}

function markStatus(row, status) {
  if (row.published) {
    return
  }
  const current = edits.get(row.gradeId)
  if (current && current.status === status) {
    // 再次点击取消标记;草稿还有成绩/分项则恢复无标记草稿,否则移除草稿
    const hasValue =
      (current.score !== null && current.score !== undefined) ||
      COMPONENT_FIELDS.some((f) => current[f] !== null && current[f] !== undefined)
    if (hasValue) {
      edits.set(row.gradeId, { score: current.score ?? null, status: null, updatedAt: row.updatedAt })
    } else {
      edits.delete(row.gradeId)
    }
    return
  }
  // 缺考/缓考与成绩及分项互斥
  edits.set(row.gradeId, {
    score: null,
    status,
    homeworkScore: null,
    routineScore: null,
    experimentScore: null,
    finalScore: null,
    updatedAt: row.updatedAt,
  })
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

/** 批量粘贴模板下载(2026-12-15 拍板):按当前课程名单预填学号,两分区对应两种粘贴模式 */
function downloadPasteTemplate() {
  const course = courses.value.find((item) => String(item.id) === String(courseId.value))
  const lines = [
    '【说明】粘贴时只复制"学号"和分数列,不要复制本说明行与表头;两种模式二选一,删除不用的分区',
    '学号,成绩',
  ]
  rows.value.forEach((row) => lines.push(`${row.studentNo},`))
  lines.push('')
  lines.push('学号,作业,平时,实验,期末')
  rows.value.forEach((row) => lines.push(`${row.studentNo},,,,`))
  const blob = new Blob(['\ufeff' + lines.join('\r\n')], { type: 'text/csv;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = `成绩导入模板_${course ? course.courseNo : '课程'}.csv`
  link.click()
  URL.revokeObjectURL(url)
}

/** 批量粘贴:每行"学号 成绩"(单列总分)或"学号 作业 平时 实验 期末"(分项,E-14),
 * 按学号匹配名单;未匹配行高亮且不提交(任务书 5.2) */
function applyPaste() {
  const byNo = new Map(rows.value.map((row) => [row.studentNo, row]))
  const unmatched = []
  let applied = 0
  const num = '(\\d+(?:\\.\\d+)?)'
  const singleRe = new RegExp(`^(\\S+)\\s+${num}$`)
  const compRe = new RegExp(`^(\\S+)\\s+${num}\\s+${num}\\s+${num}\\s+${num}$`)
  const valid = (v) => {
    const n = Number(v)
    return !Number.isNaN(n) && n >= 0 && n <= 100
  }
  for (const line of pasteText.value.split(/\r?\n/)) {
    const trimmed = line.trim()
    if (!trimmed) {
      continue
    }
    const comp = trimmed.match(compRe)
    if (comp) {
      const row = byNo.get(comp[1])
      const values = [comp[2], comp[3], comp[4], comp[5]]
      if (row && !row.published && values.every(valid)) {
        edits.set(row.gradeId, {
          score: null,
          status: null,
          homeworkScore: Number(values[0]),
          routineScore: Number(values[1]),
          experimentScore: Number(values[2]),
          finalScore: Number(values[3]),
          updatedAt: row.updatedAt,
        })
        applied++
        continue
      }
      unmatched.push(trimmed)
      continue
    }
    const single = trimmed.match(singleRe)
    if (!single) {
      unmatched.push(trimmed)
      continue
    }
    const row = byNo.get(single[1])
    const score = Number(single[2])
    if (!row || row.published || !valid(score)) {
      unmatched.push(trimmed)
      continue
    }
    edits.set(row.gradeId, {
      score,
      status: null,
      homeworkScore: null,
      routineScore: null,
      experimentScore: null,
      finalScore: null,
      updatedAt: row.updatedAt,
    })
    applied++
  }
  pasteUnmatched.value = unmatched
  if (applied > 0) {
    message.success(`已匹配 ${applied} 条,未匹配 ${unmatched.length} 条(未匹配不提交)`)
  } else {
    message.warning('没有可应用的行,请检查"学号 成绩"或"学号 作业 平时 实验 期末"格式')
  }
}

async function saveDraft() {
  if (changedCount.value === 0) {
    message.info('没有待保存的修改')
    return
  }
  const entries = [...edits.entries()]
  // 前置校验(与后端 6011 同口径):分项模式四项必须填全;无缺考/缓考标记时总评不能为空
  const incomplete = entries.filter(([, edit]) => {
    if (edit.status === '缺考' || edit.status === '缓考') {
      return false
    }
    const comps = COMPONENT_FIELDS.map((f) => edit[f])
    const any = comps.some((v) => v !== null && v !== undefined)
    const all = comps.every((v) => v !== null && v !== undefined)
    return any ? !all : edit.score === null || edit.score === undefined
  })
  if (incomplete.length > 0) {
    message.warning(`有 ${incomplete.length} 条记录分项未填全(四项均需录入)或总评为空,请补全后再保存`)
    return
  }
  saving.value = true
  try {
    const items = entries.map(([gradeId, edit]) => ({
      gradeId,
      score: edit.score ?? null,
      status: edit.status || undefined,
      updatedAt: edit.updatedAt,
      homeworkScore: edit.homeworkScore ?? null,
      routineScore: edit.routineScore ?? null,
      experimentScore: edit.experimentScore ?? null,
      finalScore: edit.finalScore ?? null,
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

// ---- E-14 成绩比例(对接 E-11 端点) ----
const ratioSum = computed(() =>
  [
    ratioDraft.homeworkWeight,
    ratioDraft.routineWeight,
    ratioDraft.experimentWeight,
    ratioDraft.finalWeight,
  ].reduce((acc, v) => acc + (v === null || v === undefined ? 0 : Number(v) || 0), 0),
)
const ratioValid = computed(() => Math.abs(ratioSum.value - 100) < 0.001)
const ratioLocked = computed(() => ratioView.value?.locked === true)
const ratioFromDefault = computed(() => ratioView.value?.fromDefault === true)

function openRatioModal() {
  const view = ratioView.value
  ratioDraft.homeworkWeight = view ? Number(view.homeworkWeight) : null
  ratioDraft.routineWeight = view ? Number(view.routineWeight) : null
  ratioDraft.experimentWeight = view ? Number(view.experimentWeight) : null
  ratioDraft.finalWeight = view ? Number(view.finalWeight) : null
  ratioOpen.value = true
}

async function saveRatio() {
  if (!ratioValid.value) {
    message.warning('四项权重合计必须等于 100')
    return
  }
  ratioSaving.value = true
  try {
    ratioView.value = await setCourseRatio(courseId.value, {
      homeworkWeight: ratioDraft.homeworkWeight,
      routineWeight: ratioDraft.routineWeight,
      experimentWeight: ratioDraft.experimentWeight,
      finalWeight: ratioDraft.finalWeight,
    })
    ratioOpen.value = false
    message.success('比例已保存,后续分项按新比例计算加权总评')
  } catch {
    // 6010 已锁定/6013 合计校验等提示由拦截器给出
  } finally {
    ratioSaving.value = false
  }
}

function ratioLabel() {
  const view = ratioView.value
  if (!view) {
    return ''
  }
  return `作业 ${view.homeworkWeight} / 平时 ${view.routineWeight} / 实验 ${view.experimentWeight} / 期末 ${view.finalWeight}`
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
      <a-button :disabled="!courseId" @click="openRatioModal">成绩比例</a-button>
      <span v-if="ratioView" class="ratio-label">
        {{ ratioLabel() }}{{ ratioFromDefault ? ' · 兜底自默认模板' : '' }}
      </span>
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
      :scroll="{ x: 1200 }"
      :pagination="{ pageSize: 50, showTotal: (total) => `共 ${total} 人` }"
      size="middle"
      :sticky="{ offsetHeader: 152 }"
    >
      <template #emptyText>
        {{ courseId ? '暂无学生选课' : '请先选择课程' }}
      </template>
      <template #bodyCell="{ column, record }">
        <template v-if="COMPONENT_FIELDS.includes(column.key)">
          <a-input-number
            v-if="!record.published"
            :value="componentOf(record, column.key)"
            :min="0"
            :max="100"
            :step="0.1"
            style="width: 84px"
            @change="(value) => onComponentChange(record, column.key, value)"
            @blur="() => onComponentBlur(record, column.key)"
          />
          <span v-else>{{ componentOf(record, column.key) ?? '-' }}</span>
        </template>
        <template v-else-if="column.key === 'score'">
          <a-input-number
            v-if="!record.published && !isComponentEditing(record)"
            :value="record.score"
            :min="0"
            :max="100"
            :step="0.1"
            style="width: 90px"
            @change="(value) => onScoreChange(record, value)"
            @blur="() => onScoreBlur(record)"
          />
          <a-tooltip
            v-else-if="!record.published"
            title="分项模式:按当前比例实时加权,四项填全后生效"
          >
            <span class="preview-score">{{ record.score ?? '待填全' }}</span>
          </a-tooltip>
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
      <div class="paste-actions">
        <a-button :disabled="rows.length === 0" @click="downloadPasteTemplate">
          <template #icon><DownloadOutlined /></template>
          下载模板(按名单预填学号)
        </a-button>
      </div>
      <a-textarea
        v-model:value="pasteText"
        :rows="10"
        placeholder="每行一条:学号 成绩(单列总分)&#10;或:学号 作业 平时 实验 期末(分项模式)&#10;例如:3248950001 88.5&#10;例如:3248950001 90 85 78 92"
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

    <a-modal
      v-model:open="ratioOpen"
      title="成绩比例设置(加权总评 = Σ(分项×权重)/100,四舍五入取整)"
      :width="560"
      ok-text="保存比例"
      :ok-button-props="{ disabled: ratioLocked }"
      :confirm-loading="ratioSaving"
      @ok="saveRatio"
    >
      <a-alert
        v-if="ratioLocked"
        type="warning"
        show-icon
        message="该课程成绩已发布,比例已锁定(6010);如需调整请由管理员回退成绩后再设置。"
        style="margin-bottom: 12px"
      />
      <a-alert
        v-if="ratioFromDefault"
        type="info"
        show-icon
        message="该课程未单独配置比例,当前值兜底自学校默认模板;保存后将建立课程级比例。"
        style="margin-bottom: 12px"
      />
      <div class="ratio-grid">
        <div class="ratio-item">
          <span class="ratio-name">作业权重</span>
          <a-input-number
            v-model:value="ratioDraft.homeworkWeight"
            :min="0"
            :max="100"
            :step="0.5"
            style="width: 110px"
          />
        </div>
        <div class="ratio-item">
          <span class="ratio-name">平时权重</span>
          <a-input-number
            v-model:value="ratioDraft.routineWeight"
            :min="0"
            :max="100"
            :step="0.5"
            style="width: 110px"
          />
        </div>
        <div class="ratio-item">
          <span class="ratio-name">实验权重</span>
          <a-input-number
            v-model:value="ratioDraft.experimentWeight"
            :min="0"
            :max="100"
            :step="0.5"
            style="width: 110px"
          />
        </div>
        <div class="ratio-item">
          <span class="ratio-name">期末权重</span>
          <a-input-number
            v-model:value="ratioDraft.finalWeight"
            :min="0"
            :max="100"
            :step="0.5"
            style="width: 110px"
          />
        </div>
      </div>
      <div class="ratio-sum">
        合计:
        <a-tag :color="ratioValid ? 'green' : 'red'">{{ ratioSum }} / 100</a-tag>
        <span v-if="!ratioValid" class="ratio-hint">四项权重合计必须等于 100(6013)</span>
      </div>
      <a-alert
        type="info"
        show-icon
        message="弹窗打开期间,名单中分项已填全的记录按本草稿比例实时预览加权总评;分项模式保存时四项必须全部录入。"
        style="margin-top: 8px"
      />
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

.paste-actions {
  margin-bottom: 8px;
}

.unmatched-line {
  color: #d46b08;
  font-family: monospace;
}

.ratio-label {
  color: rgba(0, 0, 0, 0.45);
  font-size: 12px;
  font-weight: normal;
}

.preview-score {
  color: #1677ff;
  font-weight: 600;
}

.ratio-grid {
  display: flex;
  flex-wrap: wrap;
  gap: 12px 24px;
  margin-bottom: 12px;
}

.ratio-item {
  display: flex;
  align-items: center;
  gap: 8px;
}

.ratio-name {
  color: rgba(0, 0, 0, 0.65);
}

.ratio-sum {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
}

.ratio-hint {
  color: #cf1322;
  font-size: 12px;
}
</style>
