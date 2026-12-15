<script setup>
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ReloadOutlined, SearchOutlined } from '@ant-design/icons-vue'
import { listTeachingCourses } from '../../api/course'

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
  semester: '',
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
  { title: '课程名称', dataIndex: 'name', key: 'name' },
  { title: '学分', dataIndex: 'credits', key: 'credits', width: 70 },
  { title: '学期', dataIndex: 'semester', key: 'semester', width: 120 },
  { title: '容量/已选/余量', key: 'seats', width: 150 },
  { title: '状态', dataIndex: 'status', key: 'status', width: 100 },
  { title: '点名册', key: 'roster', width: 90 },
]

onMounted(fetchData)

async function fetchData() {
  loading.value = true
  try {
    const params = { page: pagination.current, size: pagination.pageSize }
    if (filters.semester.trim()) params.semester = filters.semester.trim()
    const data = await listTeachingCourses(params)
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

// 点名册打印视图(D-13)
const router = useRouter()
function openRoster(record) {
  router.push({ path: `/teaching/roster/${record.id}` })
}
</script>

<template>
  <div class="page">
    <a-card>
      <div class="toolbar">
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
        <a-button @click="((filters.semester = ''), search())">
          <template #icon><ReloadOutlined /></template>
          重置
        </a-button>
        <div class="spacer" />
        <span class="hint">仅显示本人任教课程,只读;成绩录入请前往「成绩录入」。</span>
      </div>

      <a-table
        :columns="columns"
        :data-source="rows"
        :loading="loading"
        row-key="id"
        :pagination="pagination"
        @change="handleTableChange"
        size="middle"
        :sticky="{ offsetHeader: 112 }"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'seats'">
            <span>
              {{ record.capacity }} / {{ record.selectedCount }} /
              <a-tag :color="record.remaining === 0 ? 'red' : record.remaining <= 5 ? 'orange' : 'green'">
                余 {{ record.remaining }}
              </a-tag>
            </span>
          </template>
          <template v-else-if="column.key === 'status'">
            <a-tag :color="STATUS_COLOR[record.status] || 'default'">{{ record.status }}</a-tag>
          </template>
          <template v-else-if="column.key === 'roster'">
            <a-button size="small" @click="openRoster(record)">点名册</a-button>
          </template>
        </template>
      </a-table>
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
</style>
