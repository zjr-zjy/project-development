<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ReloadOutlined, SearchOutlined } from '@ant-design/icons-vue'
import { listCourses } from '../../api/course'
import CourseRoster from './CourseRoster.vue'

/**
 * 选课管理(D-07,管理员):选择任意课程查看选课名单,支持导出(仅管理员)。
 */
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
  keyword: '',
  semester: '',
})
const pagination = reactive({
  current: 1,
  pageSize: 10,
  total: 0,
  showSizeChanger: true,
  showTotal: (total) => `共 ${total} 门`,
})

const selectedCourseId = ref('')
const selectedCourse = computed(() =>
  rows.value.find((course) => String(course.id) === String(selectedCourseId.value)),
)

const courseColumns = [
  { title: '编号', dataIndex: 'courseNo', key: 'courseNo', width: 130 },
  { title: '课程名称', dataIndex: 'name', key: 'name' },
  { title: '学期', dataIndex: 'semester', key: 'semester', width: 120 },
  { title: '任课教师', dataIndex: 'teacherName', key: 'teacherName', width: 110 },
  { title: '已选/余量', key: 'seats', width: 110 },
  { title: '状态', dataIndex: 'status', key: 'status', width: 100 },
]

onMounted(fetchData)

async function fetchData() {
  loading.value = true
  try {
    const params = { page: pagination.current, size: pagination.pageSize }
    if (filters.keyword.trim()) params.name = filters.keyword.trim()
    if (filters.semester.trim()) params.semester = filters.semester.trim()
    const data = await listCourses(params)
    rows.value = data.items || []
    pagination.total = data.total || 0
    // 选中课程不在当前页时清空选择,避免名单与列表错位
    if (selectedCourseId.value && !rows.value.some((c) => String(c.id) === selectedCourseId.value)) {
      selectedCourseId.value = ''
    }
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
  filters.keyword = ''
  filters.semester = ''
  search()
}

function handleTableChange(page) {
  pagination.current = page.current
  pagination.pageSize = page.pageSize
  fetchData()
}

function onRowSelect(record) {
  selectedCourseId.value = String(record.id)
}
</script>

<template>
  <div class="page">
    <a-card title="选择课程">
      <div class="toolbar">
        <a-input
          v-model:value="filters.keyword"
          placeholder="课程名称"
          style="width: 200px"
          allow-clear
          @press-enter="search"
        />
        <a-input
          v-model:value="filters.semester"
          placeholder="学期,如 2026-2027-1"
          style="width: 180px"
          allow-clear
          @press-enter="search"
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
        <span class="hint">点击行选中课程,下方展示选课名单并可导出。</span>
      </div>

      <a-table
        :columns="courseColumns"
        :data-source="rows"
        :loading="loading"
        row-key="id"
        :pagination="pagination"
        @change="handleTableChange"
        :row-class-name="(record) => (String(record.id) === selectedCourseId ? 'selected-row' : '')"
        :custom-row="(record) => ({ onClick: () => onRowSelect(record) })"
        size="middle"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'seats'">
            <span>{{ record.selectedCount }} / 余 {{ record.remaining }}</span>
          </template>
          <template v-else-if="column.key === 'status'">
            <a-tag :color="STATUS_COLOR[record.status] || 'default'">{{ record.status }}</a-tag>
          </template>
        </template>
      </a-table>
    </a-card>

    <a-card class="roster-card" :title="selectedCourse ? `选课名单:${selectedCourse.courseNo} ${selectedCourse.name}` : '选课名单'">
      <CourseRoster
        :course-id="selectedCourseId"
        :allow-export="true"
        :course-no="selectedCourse?.courseNo || ''"
      />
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

.spacer {
  flex: 1;
}

.hint {
  color: rgba(0, 0, 0, 0.45);
  font-size: 12px;
}

.roster-card {
  margin-top: 16px;
}

:deep(.selected-row) {
  background: #e6f4ff;
}
</style>
