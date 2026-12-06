<script setup>
import { onMounted, reactive, ref } from 'vue'
import { message, Modal } from 'ant-design-vue'
import { ReloadOutlined, SearchOutlined } from '@ant-design/icons-vue'
import { enrollCourse, listAvailableCourses } from '../../api/enrollment'

const emit = defineEmits(['changed'])

const CATEGORY_OPTIONS = ['必修', '选修', '限选']

const loading = ref(false)
const enrollingId = ref('')
const rows = ref([])
const filters = reactive({
  keyword: '',
  teacherName: '',
  category: '',
  semester: '',
})
const pagination = reactive({
  current: 1,
  pageSize: 10,
  total: 0,
  showSizeChanger: true,
  showTotal: (total) => `共 ${total} 门`,
})

const columns = [
  { title: '课程编号', dataIndex: 'courseNo', key: 'courseNo', width: 110 },
  { title: '课程名称', dataIndex: 'name', key: 'name' },
  { title: '学分', dataIndex: 'credits', key: 'credits', width: 70 },
  { title: '任课教师', dataIndex: 'teacherName', key: 'teacherName', width: 110 },
  { title: '类别', dataIndex: 'category', key: 'category', width: 80 },
  { title: '容量/余量', key: 'seats', width: 120 },
  { title: '操作', key: 'action', width: 110 },
]

onMounted(fetchData)

async function fetchData() {
  loading.value = true
  try {
    const params = { page: pagination.current, size: pagination.pageSize }
    if (filters.keyword.trim()) params.keyword = filters.keyword.trim()
    if (filters.teacherName.trim()) params.teacherName = filters.teacherName.trim()
    if (filters.category) params.category = filters.category
    if (filters.semester.trim()) params.semester = filters.semester.trim()
    const data = await listAvailableCourses(params)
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
  filters.keyword = ''
  filters.teacherName = ''
  filters.category = ''
  filters.semester = ''
  search()
}

function handleTableChange(page) {
  pagination.current = page.current
  pagination.pageSize = page.pageSize
  fetchData()
}

defineExpose({ fetchData })

function canEnroll(record) {
  return !record.enrolled && record.remaining > 0
}

function onEnroll(record) {
  enrollingId.value = record.courseId
  enrollCourse(record.courseId)
    .then((data) => {
      message.success(`选课成功,当前余量 ${data.remaining}`)
      fetchData()
      emit('changed')
    })
    .catch((error) => {
      // 5008 并发冲突可重试一次,其余错误由拦截器提示
      if (error?.code === 5008) {
        message.warning('操作繁忙,已自动重试')
        enrollCourse(record.courseId)
          .then(() => {
            message.success('选课成功')
            fetchData()
            emit('changed')
          })
          .catch(() => {})
      }
    })
    .finally(() => {
      enrollingId.value = ''
    })
}

function confirmEnroll(record) {
  Modal.confirm({
    title: '确认选课?',
    content: `课程「${record.name}」(${record.credits} 学分,任课教师 ${record.teacherName}),余量 ${record.remaining}`,
    okText: '选课',
    cancelText: '取消',
    onOk: () => onEnroll(record),
  })
}
</script>

<template>
  <div>
    <div class="toolbar">
      <a-input
        v-model:value="filters.keyword"
        placeholder="课程名称/编号"
        style="width: 180px"
        allow-clear
        @press-enter="search"
      />
      <a-input
        v-model:value="filters.teacherName"
        placeholder="任课教师"
        style="width: 140px"
        allow-clear
        @press-enter="search"
      />
      <a-select
        v-model:value="filters.category"
        placeholder="类别"
        style="width: 110px"
        allow-clear
        :options="CATEGORY_OPTIONS.map((value) => ({ value, label: value }))"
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
    </div>

    <a-table
      :columns="columns"
      :data-source="rows"
      :loading="loading"
      row-key="courseId"
      :pagination="pagination"
      @change="handleTableChange"
      size="middle"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'seats'">
          <span>
            {{ record.capacity }} /
            <a-tag :color="record.remaining === 0 ? 'red' : record.remaining <= 5 ? 'orange' : 'green'">
              余 {{ record.remaining }}
            </a-tag>
          </span>
        </template>
        <template v-else-if="column.key === 'action'">
          <a-tag v-if="record.enrolled" color="blue">已选</a-tag>
          <a-tag v-else-if="record.remaining === 0" color="red">已满</a-tag>
          <a-button
            v-else
            type="primary"
            size="small"
            :loading="enrollingId === record.courseId"
            @click="confirmEnroll(record)"
          >
            选课
          </a-button>
        </template>
      </template>
    </a-table>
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
</style>
