<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowLeftOutlined, SearchOutlined } from '@ant-design/icons-vue'
import { message } from 'ant-design-vue'
import { listCourses, listTeachingCourses } from '../../api/course'
import { listTeacherOptions } from '../../api/teacher'
import {
  getClassStatistics,
  getDefaultRatio,
  getCourseStatistics,
  getTeacherClasses,
  setDefaultRatio,
} from '../../api/grade'
import { useUserStore } from '../../stores/user'

/**
 * 成绩统计(E-10,FR-GRD-04/E-09 页面):课程统计(平均/最高/最低/及格率)与分数段
 * 图表(条形+表格,人数与占比同时展示,不单靠颜色区分)、班级统计(班级+学期)。
 * 支持从成绩录入/管理查询页带 courseId/semester 跳转进入。
 * E-14:管理员可见学校默认成绩比例模板入口(仅 ADMIN 渲染,教师访问本页不受影响)。
 */
const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
const isAdmin = computed(() => userStore.user?.role === 'ADMIN')

const courses = ref([])
const stats = ref(null)
const statsLoading = ref(false)
const form = reactive({
  // 空态用 undefined 而非空串:antd select 的 value 为空串时 placeholder 不渲染(2026-12-15 修正)
  courseId: route.query.courseId ? String(route.query.courseId) : undefined,
  // 班级/学期由用户输入,不硬编码具体班级(避免演示环境数据误导);带 semester 跳转时自动回填
  semester: route.query.semester ? String(route.query.semester) : '',
  className: '',
  teacherId: undefined,
})
const classStats = ref(null)
const classLoading = ref(false)

// E-16 走查拍板:班级统计为教师专有口径(仅本人课程);管理员差异化——按教师检索其所带班级
const teachers = ref([])
const teacherClassOptions = ref([])

const teacherOptions = computed(() => teachers.value.map((t) => ({
  value: t.id,
  label: `${t.teacherNo} ${t.name}`,
})))
const classNameOptions = computed(() => {
  const seen = new Set()
  return teacherClassOptions.value
    .filter((o) => !form.semester || o.semester === form.semester)
    .filter((o) => (seen.has(o.className) ? false : (seen.add(o.className), true)))
    .map((o) => ({ value: o.className, label: o.className }))
})
const semesterOptions = computed(() => {
  const seen = new Set()
  return teacherClassOptions.value
    .filter((o) => !seen.has(o.semester) && (seen.add(o.semester), true))
    .map((o) => ({ value: o.semester, label: o.semester }))
})

const RANGES = ['<60', '60-69', '70-79', '80-89', '90-100']

const maxRatio = computed(() => {
  if (!stats.value || !stats.value.distribution) {
    return 1
  }
  return Math.max(...stats.value.distribution.map((bucket) => Number(bucket.ratio) || 0), 0.0001)
})

// ---- E-14 学校默认成绩比例模板(仅管理员) ----
const defaultRatio = ref(null)
const defaultSaving = ref(false)
const defaultDraft = reactive({
  homeworkWeight: null,
  routineWeight: null,
  experimentWeight: null,
  finalWeight: null,
})
const defaultSum = computed(() =>
  [
    defaultDraft.homeworkWeight,
    defaultDraft.routineWeight,
    defaultDraft.experimentWeight,
    defaultDraft.finalWeight,
  ].reduce((acc, v) => acc + (v === null || v === undefined ? 0 : Number(v) || 0), 0),
)
const defaultValid = computed(() => Math.abs(defaultSum.value - 100) < 0.001)

async function loadDefaultRatio() {
  defaultRatio.value = await getDefaultRatio().catch(() => null)
  const view = defaultRatio.value
  if (view) {
    defaultDraft.homeworkWeight = Number(view.homeworkWeight)
    defaultDraft.routineWeight = Number(view.routineWeight)
    defaultDraft.experimentWeight = Number(view.experimentWeight)
    defaultDraft.finalWeight = Number(view.finalWeight)
  }
}

async function saveDefaultRatio() {
  if (!defaultValid.value) {
    message.warning('四项权重合计必须等于 100')
    return
  }
  defaultSaving.value = true
  try {
    defaultRatio.value = await setDefaultRatio({
      homeworkWeight: defaultDraft.homeworkWeight,
      routineWeight: defaultDraft.routineWeight,
      experimentWeight: defaultDraft.experimentWeight,
      finalWeight: defaultDraft.finalWeight,
    })
    message.success('默认模板已保存,未单独配置比例的课程将按新模板兜底')
  } catch {
    // 校验失败提示由拦截器给出
  } finally {
    defaultSaving.value = false
  }
}

onMounted(async () => {
  if (isAdmin.value) {
    loadDefaultRatio()
    teachers.value = await listTeacherOptions().catch(() => [])
  }
  // 课程下拉按角色分流(2026-12-15 走查拍板):教师仅列本人任教课程(/courses/teaching,后端归属校验兜底),
  // 管理员保持全量;教师无任教课程时下拉为空,由模板提示
  if (isAdmin.value) {
    courses.value = await listCourses({ page: 1, size: 100 })
      .then((data) => data.items || [])
      .catch(() => [])
  } else {
    courses.value = await listTeachingCourses({ page: 1, size: 100 })
      .then((data) => data.items || [])
      .catch(() => [])
  }
  if (form.courseId) {
    fetchCourseStats()
  }
  // 进入页面不再弹"请选择班级和学期"警告(2026-12-15 拍板删除):仅带参进入或条件齐全时自动查询
  if (form.className.trim() && form.semester.trim()) {
    fetchClassStats()
  }
})

async function loadTeacherClasses() {
  if (!form.teacherId) {
    teacherClassOptions.value = []
    return
  }
  teacherClassOptions.value = await getTeacherClasses({ teacherId: form.teacherId })
    .then((data) => data || [])
    .catch(() => [])
}

// 返回(2026-12-15 走查增强,拍板智能返回):有浏览历史则回上一页(保留来源页查询状态,
// 从成绩录入/管理查询带 courseId 跳来的场景由浏览器 history 天然还原 query);
// 直接输 URL 进入(history 无上级)时回角色默认页:管理员→成绩管理,教师→成绩录入
function goBack() {
  if (window.history.state && window.history.state.back) {
    router.back()
    return
  }
  router.push(isAdmin.value ? '/admin/grades' : '/grade-input')
}

function onTeacherChange() {
  form.className = ''
  form.semester = ''
  classStats.value = null
  loadTeacherClasses()
}

function onSemesterChange() {
  if (form.className && !classNameOptions.value.some((o) => o.value === form.className)) {
    form.className = ''
    classStats.value = null
  }
}

async function fetchCourseStats() {
  if (!form.courseId) {
    message.warning('请先选择课程')
    return
  }
  statsLoading.value = true
  try {
    stats.value = await getCourseStatistics(form.courseId)
  } catch {
    // 错误提示由 axios 拦截器统一处理
  } finally {
    statsLoading.value = false
  }
}

async function fetchClassStats() {
  if (!form.className.trim() || !form.semester.trim()) {
    // 条件不齐时静默返回,不再弹窗(2026-12-15 拍板删除"请先选择班级和学期"警告)
    return
  }
  classLoading.value = true
  try {
    classStats.value = await getClassStatistics({
      className: form.className.trim(),
      semester: form.semester.trim(),
    })
  } catch {
    // 错误提示由 axios 拦截器统一处理
  } finally {
    classLoading.value = false
  }
}

function ratioPercent(ratio) {
  return `${(Number(ratio) * 100).toFixed(1)}%`
}

function barWidth(ratio) {
  return `${Math.max((Number(ratio) / Number(maxRatio.value)) * 100, 2)}%`
}

function format(value) {
  return value === null || value === undefined ? '-' : value
}
</script>

<template>
  <div>
    <div class="toolbar" style="margin-bottom: 12px">
      <a-button @click="goBack">
        <template #icon><ArrowLeftOutlined /></template>
        返回
      </a-button>
      <span class="page-tip">从成绩录入/管理查询跳转进入时,返回将回到来源页</span>
    </div>
    <a-card v-if="isAdmin" title="学校默认成绩比例模板(E-14)" size="small" style="margin-bottom: 16px">
      <div class="toolbar">
        <span class="hint">作用于未单独配置比例的课程(兜底 DEFAULT);课程级比例请在成绩录入页设置</span>
      </div>
      <div class="ratio-grid">
        <div class="ratio-item">
          <span class="ratio-name">作业权重</span>
          <a-input-number
            v-model:value="defaultDraft.homeworkWeight"
            :min="0"
            :max="100"
            :step="0.5"
            style="width: 110px"
          />
        </div>
        <div class="ratio-item">
          <span class="ratio-name">平时权重</span>
          <a-input-number
            v-model:value="defaultDraft.routineWeight"
            :min="0"
            :max="100"
            :step="0.5"
            style="width: 110px"
          />
        </div>
        <div class="ratio-item">
          <span class="ratio-name">实验权重</span>
          <a-input-number
            v-model:value="defaultDraft.experimentWeight"
            :min="0"
            :max="100"
            :step="0.5"
            style="width: 110px"
          />
        </div>
        <div class="ratio-item">
          <span class="ratio-name">期末权重</span>
          <a-input-number
            v-model:value="defaultDraft.finalWeight"
            :min="0"
            :max="100"
            :step="0.5"
            style="width: 110px"
          />
        </div>
        <a-tag :color="defaultValid ? 'green' : 'red'">合计 {{ defaultSum }} / 100</a-tag>
        <a-button type="primary" :loading="defaultSaving" @click="saveDefaultRatio">保存模板</a-button>
      </div>
    </a-card>

    <a-card title="课程统计" size="small" style="margin-bottom: 16px">
      <div class="toolbar">
        <a-select
          v-model:value="form.courseId"
          show-search
          option-filter-prop="label"
          style="width: 340px"
          :placeholder="isAdmin ? '选择课程' : '选择本人任教课程'"
          :options="courses.map((c) => ({ value: c.id, label: `${c.courseNo} ${c.name}(${c.semester})` }))"
        />
        <a-alert
          v-if="!isAdmin && courses.length === 0"
          type="info"
          show-icon
          class="tip"
          message="暂无本人任教课程:课程统计仅支持查看自己任教的课程,请先确认任课安排已发布。"
        />
        <a-button type="primary" @click="fetchCourseStats">
          <template #icon><SearchOutlined /></template>
          查询
        </a-button>
      </div>

      <a-spin :spinning="statsLoading">
        <a-descriptions v-if="stats" :column="4" size="small" bordered>
          <a-descriptions-item label="有分数记录">{{ stats.count }}</a-descriptions-item>
          <a-descriptions-item label="平均分">{{ format(stats.avgScore) }}</a-descriptions-item>
          <a-descriptions-item label="最高分">{{ format(stats.maxScore) }}</a-descriptions-item>
          <a-descriptions-item label="最低分">{{ format(stats.minScore) }}</a-descriptions-item>
          <a-descriptions-item label="及格率" :span="4">
            {{ stats.passRate === null ? '-' : ratioPercent(stats.passRate) }}
            <span class="hint">(缺考计入不及格,缓考不入分母)</span>
          </a-descriptions-item>
        </a-descriptions>

        <template v-if="stats">
          <div class="section-title">分数段分布(人数与占比)</div>
          <div v-for="bucket in stats.distribution" :key="bucket.range" class="bar-row">
            <span class="bar-label">{{ bucket.range }}</span>
            <div class="bar-track">
              <div class="bar-fill" :style="{ width: barWidth(bucket.ratio) }"></div>
            </div>
            <span class="bar-value">{{ bucket.count }} 人 / {{ ratioPercent(bucket.ratio) }}</span>
          </div>
        </template>
      </a-spin>
    </a-card>

    <a-card title="班级统计" size="small">
      <div class="toolbar">
        <template v-if="isAdmin">
          <a-select
            v-model:value="form.teacherId"
            :options="teacherOptions"
            show-search
            option-filter-prop="label"
            placeholder="选择教师"
            style="width: 200px"
            allow-clear
            @change="onTeacherChange"
          />
          <a-select
            v-model:value="form.className"
            :options="classNameOptions"
            show-search
            option-filter-prop="label"
            :placeholder="form.teacherId ? '班级(该教师所带)' : '先选择教师'"
            :disabled="!form.teacherId"
            style="width: 190px"
            allow-clear
          />
          <a-select
            v-model:value="form.semester"
            :options="semesterOptions"
            :placeholder="form.teacherId ? '学期' : '先选择教师'"
            :disabled="!form.teacherId"
            style="width: 170px"
            allow-clear
            @change="onSemesterChange"
          />
          <span class="hint">管理员可按教师检索其所带班级的班级统计</span>
        </template>
        <template v-else>
          <a-input v-model:value="form.className" placeholder="班级" style="width: 160px" />
          <a-input v-model:value="form.semester" placeholder="学期" style="width: 160px" />
          <span class="hint">教师查询时仅统计本人课程范围内的成绩</span>
        </template>
        <a-button type="primary" :loading="classLoading" @click="fetchClassStats">
          <template #icon><SearchOutlined /></template>
          查询
        </a-button>
      </div>
      <a-descriptions v-if="classStats" :column="4" size="small" bordered>
        <a-descriptions-item label="学生数">{{ classStats.studentCount }}</a-descriptions-item>
        <a-descriptions-item label="平均分(按学生均值)">{{ format(classStats.avgScore) }}</a-descriptions-item>
        <a-descriptions-item label="平均学分绩点">{{ format(classStats.avgGpa) }}</a-descriptions-item>
        <a-descriptions-item label="及格率">
          {{ ratioPercent(classStats.passRate) }}
        </a-descriptions-item>
      </a-descriptions>
    </a-card>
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

.page-tip {
  color: rgba(0, 0, 0, 0.45);
  font-size: 12px;
}

.section-title {
  font-weight: 600;
  margin: 16px 0 8px;
}

.bar-row {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 8px;
}

.bar-label {
  width: 60px;
  text-align: right;
  font-family: monospace;
}

.bar-track {
  flex: 1;
  height: 16px;
  background: #f0f2f5;
  border-radius: 4px;
  overflow: hidden;
}

.bar-fill {
  height: 100%;
  background: #1677ff;
  border-right: 1px solid rgba(255, 255, 255, 0.6);
}

.bar-value {
  width: 150px;
  color: rgba(0, 0, 0, 0.65);
  font-size: 12px;
}

.hint {
  color: rgba(0, 0, 0, 0.45);
  font-size: 12px;
}

.ratio-grid {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px 24px;
  margin-bottom: 8px;
}

.ratio-item {
  display: flex;
  align-items: center;
  gap: 8px;
}

.ratio-name {
  color: rgba(0, 0, 0, 0.65);
}
</style>
