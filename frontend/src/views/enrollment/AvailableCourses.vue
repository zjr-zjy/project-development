<script setup>
import { onMounted, reactive, ref } from 'vue'
import { message, Modal } from 'ant-design-vue'
import { ReloadOutlined, SearchOutlined } from '@ant-design/icons-vue'
import { enrollCourse, listAllMyEnrollments, listAvailableCourses } from '../../api/enrollment'

const emit = defineEmits(['changed'])

const CATEGORY_OPTIONS = ['必修', '选修', '限选']

/** 每学期选课学分上限(二期验收走查拍板:固定值 20,与后端 5010 校验一致) */
const CREDIT_CAP = 20

const loading = ref(false)
const enrollingId = ref('')
const rows = ref([])
/** 本学期已选学分合计(选课/退课后随 fetchData 热刷新) */
const usedCredits = ref(0)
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
    await fetchUsedCredits()
  } catch {
    // 错误提示由 axios 拦截器统一处理
  } finally {
    loading.value = false
  }
}

/**
 * 已选学分合计(二期走查加固):按当前查询学期取本人"已选"课程学分求和,
 * 与可选课程列表同学期口径;选课/退课成功后随 fetchData 即时刷新(热更新)。
 */
async function fetchUsedCredits() {
  try {
    const semester = filters.semester.trim() || rows.value[0]?.semester || ''
    const items = await listAllMyEnrollments(semester || undefined)
    usedCredits.value = items.reduce((sum, item) => sum + Number(item.credits || 0), 0)
  } catch {
    // 学分额度获取失败不阻塞列表展示,拦截仍由后端 5010 兜底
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
    && usedCredits.value + Number(record.credits || 0) <= CREDIT_CAP
}

async function onEnroll(record) {
  enrollingId.value = record.courseId
  try {
    let data
    try {
      data = await enrollCourse(record.courseId)
    } catch (error) {
      if (error?.code !== 5008) {
        return // 其他错误已由拦截器提示,finally 统一清理 loading
      }
      // 审查修复(L8):自动重试期间保持按钮 loading,不在 finally 中提前清除
      message.warning('操作繁忙,已自动重试')
      data = await enrollCourse(record.courseId)
    }
    message.success(`选课成功,当前余量 ${data.remaining}`)
    fetchData()
    emit('changed')
  } catch {
    // 重试仍失败:错误已由拦截器提示
  } finally {
    enrollingId.value = ''
  }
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
      <a-tag :color="usedCredits > CREDIT_CAP ? 'red' : 'blue'" class="credit-tag">
        本学期已选学分 {{ usedCredits }} / {{ CREDIT_CAP }}
      </a-tag>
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
          <a-tooltip v-else-if="usedCredits + Number(record.credits || 0) > CREDIT_CAP">
            <template #title>本学期已选 {{ usedCredits }} 学分,选本课将超出 {{ CREDIT_CAP }} 学分上限</template>
            <a-tag color="red">超学分</a-tag>
          </a-tooltip>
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

.credit-tag {
  margin-inline-end: 0;
  font-weight: 600;
}
</style>
