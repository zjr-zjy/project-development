<script setup>
import { onMounted, reactive, ref, watch } from 'vue'
import { DownloadOutlined, SearchOutlined } from '@ant-design/icons-vue'
import { message } from 'ant-design-vue'
import { exportCourseRoster, listCourseRoster } from '../../api/enrollment'

/**
 * 课程选课名单(复用组件):教师(本人课程)与管理员(任意课程)共用;
 * allowExport 为 true 时展示导出按钮(仅管理员入口传入)。
 */
const props = defineProps({
  courseId: { type: [String, Number], default: '' },
  allowExport: { type: Boolean, default: false },
  courseNo: { type: String, default: '' },
})

const loading = ref(false)
const exporting = ref(false)
const rows = ref([])
const keyword = ref('')
const pagination = reactive({
  current: 1,
  pageSize: 10,
  total: 0,
  showSizeChanger: true,
  showTotal: (total) => `共 ${total} 人`,
})

const columns = [
  { title: '学号', dataIndex: 'studentNo', key: 'studentNo', width: 140 },
  { title: '姓名', dataIndex: 'studentName', key: 'studentName', width: 120 },
  { title: '班级', dataIndex: 'className', key: 'className' },
  { title: '选课时间', dataIndex: 'enrollTime', key: 'enrollTime', width: 170 },
]

watch(() => props.courseId, () => {
  pagination.current = 1
  fetchData()
})
onMounted(fetchData)

async function fetchData() {
  if (!props.courseId) {
    rows.value = []
    pagination.total = 0
    return
  }
  loading.value = true
  try {
    const params = { page: pagination.current, size: pagination.pageSize }
    if (keyword.value.trim()) params.keyword = keyword.value.trim()
    const data = await listCourseRoster(props.courseId, params)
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

async function onExport() {
  exporting.value = true
  try {
    await exportCourseRoster(props.courseId, props.courseNo)
    message.success('名单已导出')
  } catch {
    // 错误提示由 axios 拦截器统一处理
  } finally {
    exporting.value = false
  }
}
</script>

<template>
  <div>
    <div class="toolbar">
      <a-input
        v-model:value="keyword"
        placeholder="学号/姓名"
        style="width: 180px"
        allow-clear
        @press-enter="search"
      />
      <a-button type="primary" @click="search">
        <template #icon><SearchOutlined /></template>
        查询
      </a-button>
      <div class="spacer" />
      <a-button v-if="allowExport && courseId" :loading="exporting" @click="onExport">
        <template #icon><DownloadOutlined /></template>
        导出名单
      </a-button>
    </div>

    <a-table
      :columns="columns"
      :data-source="rows"
      :loading="loading"
      row-key="enrollmentId"
      :pagination="pagination"
      @change="handleTableChange"
      size="middle"
    >
      <template #emptyText>
        {{ courseId ? '暂无学生选课' : '请先选择课程' }}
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

.spacer {
  flex: 1;
}
</style>
