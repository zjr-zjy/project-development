<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { message, Modal } from 'ant-design-vue'
import { ReloadOutlined } from '@ant-design/icons-vue'
import { dropEnrollment, listMyEnrollments } from '../../api/enrollment'

const emit = defineEmits(['changed'])

const loading = ref(false)
const droppingId = ref('')
const rows = ref([])
const semester = ref('')
// 审查修复(L7):循环取全部分页数据,避免固定 size:100 静默截断导致学分合计不准;
// 表格改客户端分页(学生选课量小,全量渲染无压力)
const pagination = reactive({
  pageSize: 10,
  showSizeChanger: true,
  showTotal: (total) => `共 ${total} 门`,
})

const columns = [
  { title: '课程编号', dataIndex: 'courseNo', key: 'courseNo', width: 130 },
  { title: '课程名称', dataIndex: 'name', key: 'name' },
  { title: '学分', dataIndex: 'credits', key: 'credits', width: 70 },
  { title: '任课教师', dataIndex: 'teacherName', key: 'teacherName', width: 110 },
  { title: '学期', dataIndex: 'semester', key: 'semester', width: 120 },
  { title: '选课时间', dataIndex: 'enrollTime', key: 'enrollTime', width: 180 },
  { title: '操作', key: 'action', width: 90 },
]

const totalCredits = computed(() =>
  rows.value.reduce((sum, row) => sum + Number(row.credits || 0), 0),
)

onMounted(fetchData)

async function fetchData() {
  loading.value = true
  try {
    const collected = []
    let page = 1
    let total = 0
    do {
      const params = { page, size: 100 }
      if (semester.value.trim()) params.semester = semester.value.trim()
      const data = await listMyEnrollments(params)
      total = data.total || 0
      collected.push(...(data.items || []))
      page += 1
    } while (collected.length < total && page <= 50)
    rows.value = collected
    pagination.current = 1
  } catch {
    // 错误提示由 axios 拦截器统一处理
  } finally {
    loading.value = false
  }
}

function confirmDrop(record) {
  Modal.confirm({
    title: '确认退课?',
    content: `课程「${record.name}」(${record.credits} 学分),退课后名额将被释放`,
    okText: '退课',
    okType: 'danger',
    cancelText: '取消',
    onOk: async () => {
      droppingId.value = record.enrollmentId
      try {
        await dropEnrollment(record.enrollmentId)
        message.success('退课成功,名额已释放')
        fetchData()
        emit('changed')
      } catch {
        // 5005 退课窗口关闭 / 5006 成绩已定:拦截器已提示
      } finally {
        droppingId.value = ''
      }
    },
  })
}

defineExpose({ fetchData })
</script>

<template>
  <div>
    <div class="toolbar">
      <a-input
        v-model:value="semester"
        placeholder="学期,留空取当前学期"
        style="width: 200px"
        allow-clear
        @press-enter="fetchData"
      />
      <a-button @click="fetchData">
        <template #icon><ReloadOutlined /></template>
        刷新
      </a-button>
      <div class="spacer" />
      <span class="hint">本学期共 {{ rows.length }} 门课程,合计 {{ totalCredits }} 学分</span>
    </div>

    <a-table
      :columns="columns"
      :data-source="rows"
      :loading="loading"
      row-key="enrollmentId"
      :pagination="pagination"
      size="middle"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'action'">
          <a-button danger size="small" :loading="droppingId === record.enrollmentId" @click="confirmDrop(record)">
            退课
          </a-button>
        </template>
      </template>
    </a-table>
    <p class="hint note">提示:课程截止或成绩已录入后不可退课;退课不删除记录,重新选课恢复原记录。</p>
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

.note {
  margin-top: 12px;
}
</style>
