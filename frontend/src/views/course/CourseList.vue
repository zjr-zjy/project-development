<script setup>
import { onMounted, reactive, ref } from 'vue'
import { EditOutlined, PlusOutlined, ReloadOutlined, SearchOutlined, SettingOutlined } from '@ant-design/icons-vue'
import { listCourses } from '../../api/course'
import { semesterOptions } from '../../utils/semester'
import CourseForm from './CourseForm.vue'
import OfferingDialog from './OfferingDialog.vue'

// 学期筛选与 CourseForm 共用统一口径(L6 审查修复),allow-clear 表示全部学期
const SEMESTER_OPTIONS = semesterOptions()

const STATUS_COLOR = {
  待开放: 'default',
  开放选课: 'green',
  已截止: 'orange',
  已结课: 'purple',
  停用: 'red',
}

const loading = ref(false)
const rows = ref([])
const filters = reactive({
  courseNo: '',
  name: '',
  semester: undefined,
  status: undefined,
})
const pagination = reactive({
  current: 1,
  pageSize: 10,
  total: 0,
  showSizeChanger: true,
  showTotal: (total) => `共 ${total} 条`,
})

const columns = [
  { title: '编号', dataIndex: 'courseNo', key: 'courseNo', width: 130 },
  { title: '课程名称', dataIndex: 'name', key: 'name', width: 180 },
  { title: '学分', dataIndex: 'credits', key: 'credits', width: 70 },
  { title: '学时', dataIndex: 'hours', key: 'hours', width: 70 },
  { title: '类别', dataIndex: 'category', key: 'category', width: 80 },
  { title: '学期', dataIndex: 'semester', key: 'semester', width: 120 },
  { title: '容量/已选/余量', key: 'seats', width: 130 },
  { title: '任课教师', dataIndex: 'teacherName', key: 'teacherName', width: 100 },
  { title: '状态', dataIndex: 'status', key: 'status', width: 90 },
  { title: '操作', key: 'action', width: 190 },
]

const formOpen = ref(false)
const formMode = ref('create')
const formTarget = ref(null)
const offeringOpen = ref(false)
const offeringTarget = ref(null)

onMounted(fetchData)

async function fetchData() {
  loading.value = true
  try {
    const params = { page: pagination.current, size: pagination.pageSize }
    if (filters.courseNo.trim()) params.courseNo = filters.courseNo.trim()
    if (filters.name.trim()) params.name = filters.name.trim()
    if (filters.semester) params.semester = filters.semester
    if (filters.status) params.status = filters.status
    const data = await listCourses(params)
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
  filters.courseNo = ''
  filters.name = ''
  filters.semester = undefined
  filters.status = undefined
  pagination.current = 1
  fetchData()
}

function handleTableChange(page) {
  pagination.current = page.current
  pagination.pageSize = page.pageSize
  fetchData()
}

function openCreate() {
  formMode.value = 'create'
  formTarget.value = null
  formOpen.value = true
}

function openEdit(record) {
  formMode.value = 'edit'
  formTarget.value = record
  formOpen.value = true
}

function openOffering(record) {
  offeringTarget.value = record
  offeringOpen.value = true
}

function onSaved() {
  formOpen.value = false
  offeringOpen.value = false
  fetchData()
}
</script>

<template>
  <div class="page">
    <a-card>
      <div class="toolbar">
        <a-input v-model:value="filters.courseNo" placeholder="编号(精确)" style="width: 130px" allow-clear />
        <a-input v-model:value="filters.name" placeholder="名称(模糊)" style="width: 150px" allow-clear />
        <a-select
          v-model:value="filters.semester"
          placeholder="学期(全部)"
          style="width: 160px"
          allow-clear
          show-search
          option-filter-prop="label"
          :options="SEMESTER_OPTIONS"
        />
        <a-select
          v-model:value="filters.status"
          placeholder="状态"
          style="width: 110px"
          allow-clear
          :options="['待开放', '开放选课', '已截止', '已结课', '停用'].map((s) => ({ value: s, label: s }))"
        />
        <a-button type="primary" @click="search">
          <template #icon><SearchOutlined /></template>
          查询
        </a-button>
        <a-button @click="resetFilters">
          <template #icon><ReloadOutlined /></template>
          重置
        </a-button>
        <div class="spacer" />
        <a-button type="primary" @click="openCreate">
          <template #icon><PlusOutlined /></template>
          新增课程
        </a-button>
      </div>

      <a-table
        :columns="columns"
        :data-source="rows"
        :loading="loading"
        row-key="id"
        :pagination="pagination"
        @change="handleTableChange"
        size="middle"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'seats'">
            <span :class="{ 'seat-full': record.remaining === 0 }">
              {{ record.capacity }} / {{ record.selectedCount }} /
              <a-tag :color="record.remaining === 0 ? 'red' : record.remaining <= 5 ? 'orange' : 'green'">
                余 {{ record.remaining }}
              </a-tag>
            </span>
          </template>
          <template v-else-if="column.key === 'status'">
            <a-tag :color="STATUS_COLOR[record.status] || 'default'">{{ record.status }}</a-tag>
          </template>
          <template v-else-if="column.key === 'action'">
            <a-space>
              <a-button size="small" type="link" @click="openEdit(record)">
                <EditOutlined /> 编辑
              </a-button>
              <a-button size="small" type="link" @click="openOffering(record)">
                <SettingOutlined /> 开课设置
              </a-button>
            </a-space>
          </template>
        </template>
      </a-table>
    </a-card>

    <CourseForm v-model:open="formOpen" :mode="formMode" :course="formTarget" @saved="onSaved" />
    <OfferingDialog v-model:open="offeringOpen" :course="offeringTarget" @saved="onSaved" />
  </div>
</template>

<style scoped>
.toolbar {
  display: flex;
  gap: 8px;
  margin-bottom: 16px;
  flex-wrap: wrap;
}

.spacer {
  flex: 1;
}

.seat-full {
  font-weight: 600;
}
</style>
