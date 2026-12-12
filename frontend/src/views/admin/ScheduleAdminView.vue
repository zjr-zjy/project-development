<template>
  <a-card :bordered="false">
    <div class="toolbar">
      <div class="filters">
        <a-select
          v-model:value="filters.semester"
          :options="semesterOptions()"
          placeholder="学期"
          allow-clear
          style="width: 150px"
        />
        <a-select
          v-model:value="filters.dayOfWeek"
          :options="dayOptions"
          placeholder="星期"
          allow-clear
          style="width: 110px"
        />
        <a-input
          v-model:value="filters.venueId"
          placeholder="场地编号,如 GJ01-302"
          allow-clear
          style="width: 170px"
          @press-enter="search"
        />
        <a-button type="primary" @click="search">查询</a-button>
        <a-button @click="resetFilters">重置</a-button>
      </div>
      <a-button type="primary" @click="openCreate">
        <template #icon><PlusOutlined /></template>
        新增排课
      </a-button>
    </div>

    <a-table
      row-key="id"
      :columns="columns"
      :data-source="rows"
      :loading="loading"
      :pagination="pagination"
      :scroll="{ x: 1100 }"
      @change="handleTableChange"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'course'">
          {{ record.courseNo }} {{ record.courseName }}
        </template>
        <template v-else-if="column.key === 'slot'">
          {{ DAY_LABEL[record.dayOfWeek] }} 第{{ record.sectionStart }}-{{ record.sectionEnd }}节
        </template>
        <template v-else-if="column.key === 'venue'">
          {{ record.venueId }} {{ record.venueName }}
        </template>
        <template v-else-if="column.key === 'action'">
          <a-space>
            <a-button type="link" size="small" @click="openEdit(record)">编辑</a-button>
            <a-button type="link" size="small" danger @click="confirmDelete(record)">删除</a-button>
          </a-space>
        </template>
      </template>
    </a-table>

    <!-- 新增排课:教学班与学期随行确定,冲突校验(场地 4008/教师 4009/周次 4010)由后端返回并弹窗提示 -->
    <a-modal
      v-model:open="createOpen"
      title="新增排课"
      ok-text="保存"
      cancel-text="取消"
      :confirm-loading="saving"
      width="560px"
      @ok="submitCreate"
    >
      <a-form ref="formRef" :model="form" :rules="rules" layout="vertical" style="margin-top: 12px">
        <a-row :gutter="12">
          <a-col :span="12">
            <a-form-item label="学期" name="semester">
              <a-select
                v-model:value="form.semester"
                :options="semesterOptions()"
                placeholder="选择学期"
                @change="loadCourseOptions"
              />
            </a-form-item>
          </a-col>
          <a-col :span="12">
            <a-form-item label="教学班" name="courseId">
              <a-select
                v-model:value="form.courseId"
                :options="courseOptions"
                :loading="courseLoading"
                :disabled="!form.semester"
                show-search
                option-filter-prop="label"
                placeholder="先选学期再选教学班"
              />
            </a-form-item>
          </a-col>
        </a-row>
        <a-row :gutter="12">
          <a-col :span="12">
            <a-form-item label="星期" name="dayOfWeek">
              <a-select v-model:value="form.dayOfWeek" :options="dayOptions" placeholder="1=一,7=日" />
            </a-form-item>
          </a-col>
          <a-col :span="12">
            <a-form-item label="场地" name="venueId">
              <a-select
                v-model:value="form.venueId"
                :options="venueOptions"
                :loading="venueLoading"
                show-search
                :filter-option="false"
                placeholder="输入楼栋号筛选可用场地,如 GJ01"
                @search="onVenueSearch"
              />
            </a-form-item>
          </a-col>
        </a-row>
        <a-row :gutter="12">
          <a-col :span="12">
            <a-form-item label="起始节次" name="sectionStart">
              <a-select v-model:value="form.sectionStart" :options="sectionOptions" />
            </a-form-item>
          </a-col>
          <a-col :span="12">
            <a-form-item label="结束节次" name="sectionEnd">
              <a-select v-model:value="form.sectionEnd" :options="sectionOptions" />
            </a-form-item>
          </a-col>
        </a-row>
        <a-form-item label="周次" name="weeks">
          <a-input v-model:value="form.weeks" placeholder="如 1-16 或 1-8,10-16" />
        </a-form-item>
        <a-alert
          type="info"
          show-icon
          message="保存时进行三层冲突校验:场地占用(4008)/教师时间冲突(4009)/周次表达式(4010),冲突信息将弹窗提示。"
        />
      </a-form>
    </a-modal>

    <!-- 编辑排课:仅星期/节次/周次/场地可改,教学班与学期不可修改 -->
    <a-modal
      v-model:open="editOpen"
      title="编辑排课"
      ok-text="保存"
      cancel-text="取消"
      :confirm-loading="saving"
      width="560px"
      @ok="submitEdit"
    >
      <a-descriptions v-if="editTarget" size="small" :column="1" style="margin-top: 12px">
        <a-descriptions-item label="教学班(不可修改)">
          {{ editTarget.courseNo }} {{ editTarget.courseName }}(学期 {{ editTarget.semester }})
        </a-descriptions-item>
      </a-descriptions>
      <a-form ref="editFormRef" :model="editForm" :rules="rules" layout="vertical">
        <a-row :gutter="12">
          <a-col :span="12">
            <a-form-item label="星期" name="dayOfWeek">
              <a-select v-model:value="editForm.dayOfWeek" :options="dayOptions" />
            </a-form-item>
          </a-col>
          <a-col :span="12">
            <a-form-item label="场地" name="venueId">
              <a-select
                v-model:value="editForm.venueId"
                :options="venueOptions"
                :loading="venueLoading"
                show-search
                :filter-option="false"
                placeholder="输入楼栋号筛选可用场地,如 GJ01"
                @search="onVenueSearch"
              />
            </a-form-item>
          </a-col>
        </a-row>
        <a-row :gutter="12">
          <a-col :span="12">
            <a-form-item label="起始节次" name="sectionStart">
              <a-select v-model:value="editForm.sectionStart" :options="sectionOptions" />
            </a-form-item>
          </a-col>
          <a-col :span="12">
            <a-form-item label="结束节次" name="sectionEnd">
              <a-select v-model:value="editForm.sectionEnd" :options="sectionOptions" />
            </a-form-item>
          </a-col>
        </a-row>
        <a-form-item label="周次" name="weeks">
          <a-input v-model:value="editForm.weeks" />
        </a-form-item>
      </a-form>
    </a-modal>
  </a-card>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { Modal, message } from 'ant-design-vue'
import { PlusOutlined } from '@ant-design/icons-vue'
import { listCourses } from '../../api/course'
import {
  createSchedule,
  deleteSchedule,
  getSchedule,
  listSchedules,
  updateSchedule,
} from '../../api/schedule'
import { listVenues } from '../../api/venue'
import { semesterOptions } from '../../utils/semester'

// 星期显示统一为一二三四五六日(拍板 2026-12-12),value 仍为 1~7(1=一)
const DAY_LABEL = { 1: '一', 2: '二', 3: '三', 4: '四', 5: '五', 6: '六', 7: '日' }
const dayOptions = Object.entries(DAY_LABEL).map(([value, label]) => ({ value: Number(value), label }))
const sectionOptions = Array.from({ length: 10 }, (_, i) => ({ value: i + 1, label: `第 ${i + 1} 节` }))

const loading = ref(false)
const rows = ref([])
const filters = reactive({ semester: undefined, dayOfWeek: undefined, venueId: '' })
const pagination = reactive({
  current: 1,
  pageSize: 10,
  total: 0,
  showSizeChanger: true,
  showTotal: (total) => `共 ${total} 条`,
})

const columns = [
  { title: '教学班', key: 'course', width: 240 },
  { title: '教师', dataIndex: 'teacherName', width: 100 },
  { title: '学期', dataIndex: 'semester', width: 110 },
  { title: '时间槽', key: 'slot', width: 150 },
  { title: '周次', dataIndex: 'weeks', width: 130 },
  { title: '场地', key: 'venue', width: 180 },
  { title: '操作', key: 'action', width: 130 },
]

const courseOptions = ref([])
const courseLoading = ref(false)
const venueOptions = ref([])
const venueLoading = ref(false)

const createOpen = ref(false)
const saving = ref(false)
const formRef = ref()
const form = reactive({
  semester: undefined,
  courseId: undefined,
  dayOfWeek: undefined,
  sectionStart: undefined,
  sectionEnd: undefined,
  weeks: '',
  venueId: undefined,
})
const rules = {
  courseId: [{ required: true, message: '请选择教学班' }],
  dayOfWeek: [{ required: true, message: '请选择星期' }],
  sectionStart: [{ required: true, message: '请选择起始节次' }],
  sectionEnd: [{ required: true, message: '请选择结束节次' }],
  weeks: [{ required: true, message: '请输入周次表达式' }],
  venueId: [{ required: true, message: '请选择场地' }],
}

const editOpen = ref(false)
const editFormRef = ref()
const editTarget = ref(null)
const editForm = reactive({
  dayOfWeek: undefined,
  sectionStart: undefined,
  sectionEnd: undefined,
  weeks: '',
  venueId: undefined,
})

onMounted(() => {
  fetchData()
})

async function fetchData() {
  loading.value = true
  try {
    const params = { page: pagination.current, size: pagination.pageSize }
    if (filters.semester) params.semester = filters.semester
    if (filters.dayOfWeek) params.dayOfWeek = filters.dayOfWeek
    if (filters.venueId.trim()) params.venueId = filters.venueId.trim()
    const data = await listSchedules(params)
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

function resetFilters() {
  filters.semester = undefined
  filters.dayOfWeek = undefined
  filters.venueId = ''
  pagination.current = 1
  fetchData()
}

function handleTableChange(page) {
  pagination.current = page.current
  pagination.pageSize = page.pageSize
  fetchData()
}

// 场地选项按楼栋远程搜索:后端分页 size 上限 100,638 间场地无法一次拉全,
// 输入楼栋号前缀(编号前 4 位)加载该栋可用场地,再从结果中选具体房间
let venueSearchTimer = null

function onVenueSearch(keyword) {
  clearTimeout(venueSearchTimer)
  const match = (keyword || '').trim().toUpperCase().match(/^([GBN][JS]\d{2})/)
  if (!match) {
    venueOptions.value = []
    return
  }
  venueSearchTimer = setTimeout(async () => {
    venueLoading.value = true
    try {
      const data = await listVenues({ building: match[1], status: '可用', page: 1, size: 100 })
      venueOptions.value = (data.items || []).map((v) => ({
        value: v.venueId,
        label: `${v.venueId} ${v.venueName}(容量${v.capacity})`,
      }))
    } catch {
      // 错误提示由 axios 拦截器统一处理
    } finally {
      venueLoading.value = false
    }
  }, 250)
}

function openCreate() {
  form.semester = undefined
  form.courseId = undefined
  form.dayOfWeek = undefined
  form.sectionStart = undefined
  form.sectionEnd = undefined
  form.weeks = ''
  form.venueId = undefined
  courseOptions.value = []
  createOpen.value = true
}

async function loadCourseOptions() {
  form.courseId = undefined
  courseOptions.value = []
  if (!form.semester) return
  courseLoading.value = true
  try {
    // 后端分页 size 上限 100:一学期超过 100 个教学班时需按名称关键字缩小范围
    const data = await listCourses({ semester: form.semester, page: 1, size: 100 })
    courseOptions.value = (data.items || []).map((c) => ({
      value: c.id,
      label: `${c.courseNo} ${c.name}${c.teachingClassNo ? '(' + c.teachingClassNo + ')' : ''}`,
    }))
  } catch {
    // 错误提示由 axios 拦截器统一处理
  } finally {
    courseLoading.value = false
  }
}

async function submitCreate() {
  try {
    await formRef.value.validate()
  } catch {
    return
  }
  saving.value = true
  try {
    await createSchedule({
      courseId: form.courseId,
      dayOfWeek: form.dayOfWeek,
      sectionStart: form.sectionStart,
      sectionEnd: form.sectionEnd,
      weeks: form.weeks.trim(),
      venueId: form.venueId,
    })
    message.success('排课创建成功')
    createOpen.value = false
    pagination.current = 1
    fetchData()
  } catch {
    // 冲突(4008 场地占用/4009 教师冲突/4010 周次非法/9000 参数非法)由拦截器弹窗提示
  } finally {
    saving.value = false
  }
}

// 打开时拉详情最新值回填,PUT 以最新数据为基准(C-07 审查惯例)
async function openEdit(record) {
  editTarget.value = null
  editOpen.value = true
  try {
    const detail = await getSchedule(record.id)
    editTarget.value = detail
    editForm.dayOfWeek = detail.dayOfWeek
    editForm.sectionStart = detail.sectionStart
    editForm.sectionEnd = detail.sectionEnd
    editForm.weeks = detail.weeks
    editForm.venueId = detail.venueId
    // 按当前场地楼栋预载选项,避免编辑下拉显示裸编号
    onVenueSearch(detail.venueId)
  } catch {
    editOpen.value = false
  }
}

async function submitEdit() {
  try {
    await editFormRef.value.validate()
  } catch {
    return
  }
  saving.value = true
  try {
    await updateSchedule(editTarget.value.id, {
      dayOfWeek: editForm.dayOfWeek,
      sectionStart: editForm.sectionStart,
      sectionEnd: editForm.sectionEnd,
      weeks: editForm.weeks.trim(),
      venueId: editForm.venueId,
    })
    message.success('排课已更新')
    editOpen.value = false
    fetchData()
  } catch {
    // 冲突提示由 axios 拦截器统一处理
  } finally {
    saving.value = false
  }
}

function confirmDelete(record) {
  Modal.confirm({
    title: '确认删除该排课?',
    content: `${record.courseNo} ${record.courseName} · ${DAY_LABEL[record.dayOfWeek]} 第${record.sectionStart}-${record.sectionEnd}节 · ${record.venueName}`,
    okText: '删除',
    okType: 'danger',
    cancelText: '取消',
    onOk: async () => {
      await deleteSchedule(record.id)
      message.success('排课已删除')
      fetchData()
    },
  })
}
</script>

<style scoped>
.toolbar {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 12px;
  margin-bottom: 16px;
  flex-wrap: wrap;
}

.filters {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}
</style>
