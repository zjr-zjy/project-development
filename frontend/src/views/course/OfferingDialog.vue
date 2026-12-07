<script setup>
import { computed, ref, watch } from 'vue'
import { Modal, message } from 'ant-design-vue'
import { changeCourseStatus, getCourse, recountCourse, updateCourse } from '../../api/course'
import { listTeacherOptions } from '../../api/teacher'

const props = defineProps({
  open: { type: Boolean, default: false },
  course: { type: Object, default: null },
})
const emit = defineEmits(['update:open', 'saved'])

const TRANSITIONS = {
  待开放: ['开放选课', '停用'],
  开放选课: ['已截止', '停用'],
  已截止: ['开放选课', '已结课', '停用'],
  已结课: ['停用'],
  停用: ['待开放'],
}

const STATUS_HINT = {
  开放选课: '开放后学生立即可见并可选。',
  已截止: '截止后学生不能再选,可重新开放或结课。',
  已结课: '教学周期结束,成绩录入与发布由任课教师进行。',
  停用: '停用后课程从学生可选列表消失,历史选课与成绩保留。',
  待开放: '恢复为待开放后,可再次开放选课。',
}

const teacherOptions = ref([])
// latest:打开弹窗时从详情接口拉取的最新数据,保存时以其为基准,避免列表旧值覆盖他人改动(L6 审查修复)
const latest = ref(null)
const capacity = ref(60)
const teacherId = ref(undefined)
const savingCapacity = ref(false)
const recounting = ref(false)

// 展示与状态矩阵以最新数据为准,详情拉取失败时回退列表行数据
const view = computed(() => latest.value || props.course || {})

watch(
  () => props.open,
  async (open) => {
    if (!open || !props.course) return
    await refreshLatest()
    loadTeachers()
  },
)

async function refreshLatest() {
  try {
    // 以服务端最新详情回填,列表数据仅作为兜底
    latest.value = await getCourse(props.course.id)
  } catch {
    latest.value = { ...props.course }
  }
  capacity.value = latest.value.capacity
  teacherId.value = latest.value.teacherId
}

async function loadTeachers() {
  try {
    const items = await listTeacherOptions()
    teacherOptions.value = (items || []).map((t) => ({
      value: t.id,
      label: `${t.teacherNo} ${t.name}(${t.department})`,
    }))
  } catch {
    // 拦截器统一提示
  }
}

async function saveCapacity() {
  savingCapacity.value = true
  try {
    // 全字段 PUT 以服务端最新详情为基准,仅落本次修改的容量与教师,不覆盖他人改动
    await updateCourse(props.course.id, {
      name: latest.value.name,
      credits: Number(latest.value.credits),
      hours: latest.value.hours,
      category: latest.value.category,
      capacity: capacity.value,
      teacherId: String(teacherId.value),
      description: latest.value.description || '',
    })
    message.success('开课设置已保存')
    emit('saved')
    emit('update:open', false)
  } catch {
    // 4002 容量低于已选等由拦截器统一提示
  } finally {
    savingCapacity.value = false
  }
}

function transition(target) {
  const hint = STATUS_HINT[target] || ''
  Modal.confirm({
    title: `确认将课程状态变更为「${target}」?`,
    content: `${props.course.name}(${props.course.courseNo})。${hint}`,
    okText: '确认',
    cancelText: '取消',
    onOk: async () => {
      try {
        await changeCourseStatus(props.course.id, { status: target })
        message.success(`课程状态已变更为「${target}」`)
        emit('saved')
        emit('update:open', false)
      } catch {
        // 4003/4004 由拦截器统一提示
      }
    },
  })
}

async function recount() {
  recounting.value = true
  try {
    const data = await recountCourse(props.course.id)
    message.success(`已重算:已选 ${data.selectedCount} 人,余量 ${data.remaining}`)
    emit('saved')
  } catch {
    // 4007 由拦截器统一提示
  } finally {
    recounting.value = false
  }
}
</script>

<template>
  <a-modal
    :open="open"
    title="开课设置"
    :footer="null"
    :width="520"
    @update:open="(v) => emit('update:open', v)"
  >
    <p class="course-line">
      {{ view.name }}({{ view.courseNo }}) · {{ view.semester }} ·
      已选 {{ view.selectedCount }} / 容量 {{ view.capacity }}
    </p>

    <a-divider class="divider">容量与任课教师</a-divider>
    <a-space direction="vertical" style="width: 100%" :size="10">
      <a-space>
        <span class="field-label">选课容量</span>
        <a-input-number v-model:value="capacity" :min="1" style="width: 140px" />
        <a-button type="primary" :loading="savingCapacity" @click="saveCapacity">保存设置</a-button>
      </a-space>
      <a-space>
        <span class="field-label">任课教师</span>
        <a-select
          v-model:value="teacherId"
          :options="teacherOptions"
          show-search
          option-filter-prop="label"
          style="width: 260px"
          placeholder="按工号/姓名搜索"
        />
      </a-space>
      <p class="hint">容量不得低于已选人数;教师停用后需改派在职教师才能重新开放选课。</p>
    </a-space>

    <a-divider class="divider">选课状态</a-divider>
    <a-space wrap>
      <a-button
        v-for="target in TRANSITIONS[view.status] || []"
        :key="target"
        :type="target === '开放选课' ? 'primary' : 'default'"
        :danger="target === '停用'"
        @click="transition(target)"
      >
        {{ target === view.status ? '当前状态' : target }}
      </a-button>
    </a-space>
    <p class="hint">当前状态:{{ view.status }};非法流转由服务端校验(4003)。</p>

    <a-divider class="divider">数据修正</a-divider>
    <a-button :loading="recounting" @click="recount">从选课模块重算人数</a-button>
    <p class="hint">计数疑似异常时使用;重算结果写入审计日志。</p>
  </a-modal>
</template>

<style scoped>
.course-line {
  font-weight: 600;
  margin: 0 0 4px;
}

.divider {
  margin: 12px 0 10px;
  font-size: 13px;
}

.field-label {
  width: 72px;
  color: rgba(0, 0, 0, 0.65);
}

.hint {
  color: rgba(0, 0, 0, 0.45);
  font-size: 12px;
  margin: 6px 0 0;
}
</style>
