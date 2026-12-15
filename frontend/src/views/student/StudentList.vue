<script setup>
import { onMounted, reactive, ref } from 'vue'
import { Modal, message } from 'ant-design-vue'
import { PlusOutlined, ReloadOutlined, SearchOutlined, UploadOutlined } from '@ant-design/icons-vue'
import { changeStudentStatus, listStudents } from '../../api/student'
import StudentForm from './StudentForm.vue'
import ImportDialog from './ImportDialog.vue'

const STATUS_COLOR = { 在读: 'green', 休学: 'orange', 退学: 'red', 毕业: 'blue' }

const loading = ref(false)
const rows = ref([])
const filters = reactive({
  studentNo: '',
  name: '',
  className: '',
  major: '',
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
  { title: '学号', dataIndex: 'studentNo', key: 'studentNo', width: 150 },
  { title: '姓名', dataIndex: 'name', key: 'name', width: 100 },
  { title: '性别', dataIndex: 'gender', key: 'gender', width: 70 },
  { title: '班级', dataIndex: 'className', key: 'className' },
  { title: '专业', dataIndex: 'major', key: 'major' },
  { title: '手机号', dataIndex: 'phoneMasked', key: 'phoneMasked', width: 130 },
  { title: '学籍状态', dataIndex: 'status', key: 'status', width: 100 },
  { title: '操作', key: 'action', width: 200 },
]

// 编辑表单(新增/编辑共用 StudentForm 抽屉)
const formOpen = ref(false)
const formMode = ref('create')
const formTarget = ref(null)

// 学籍状态变更弹窗
const statusOpen = ref(false)
const statusTarget = ref(null)
const statusValue = ref(undefined)
const statusSubmitting = ref(false)

const STATUS_OPTIONS = {
  在读: ['休学', '退学', '毕业'],
  休学: ['在读', '退学'],
  退学: [],
  毕业: [],
}

// 导入弹窗
const importOpen = ref(false)

onMounted(fetchData)

async function fetchData() {
  loading.value = true
  try {
    const params = { page: pagination.current, size: pagination.pageSize }
    if (filters.studentNo.trim()) params.studentNo = filters.studentNo.trim()
    if (filters.name.trim()) params.name = filters.name.trim()
    if (filters.className.trim()) params.className = filters.className.trim()
    if (filters.major.trim()) params.major = filters.major.trim()
    if (filters.status) params.status = filters.status
    const data = await listStudents(params)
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
  filters.studentNo = ''
  filters.name = ''
  filters.className = ''
  filters.major = ''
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

function onFormSaved() {
  formOpen.value = false
  fetchData()
}

function openStatusChange(record) {
  statusTarget.value = record
  statusValue.value = undefined
  statusOpen.value = true
}

async function submitStatusChange() {
  if (!statusValue.value) {
    message.warning('请选择目标学籍状态')
    return
  }
  statusSubmitting.value = true
  try {
    await changeStudentStatus(statusTarget.value.id, { status: statusValue.value })
    message.success('学籍状态已变更')
    statusOpen.value = false
    fetchData()
  } catch {
    // 拦截器统一提示(2003 提示当前状态与可流转状态)
  } finally {
    statusSubmitting.value = false
  }
}

function confirmStatusChange() {
  const target = STATUS_OPTIONS[statusTarget.value.status] || []
  const hint = target.includes('退学') || target.includes('毕业') ? '退学/毕业将同步禁用该学生账户。' : ''
  Modal.confirm({
    title: '确认变更学籍状态?',
    content: `${statusTarget.value.name}(${statusTarget.value.studentNo}):${statusTarget.value.status} → ${statusValue.value}。${hint}`,
    okText: '确认变更',
    cancelText: '取消',
    onOk: submitStatusChange,
  })
}

function onImported() {
  importOpen.value = false
  fetchData()
}
</script>

<template>
  <div class="page">
    <a-card>
      <div class="toolbar">
        <a-input v-model:value="filters.studentNo" placeholder="学号(精确)" style="width: 150px" allow-clear />
        <a-input v-model:value="filters.name" placeholder="姓名(模糊)" style="width: 130px" allow-clear />
        <a-input v-model:value="filters.className" placeholder="班级(模糊)" style="width: 130px" allow-clear />
        <a-input v-model:value="filters.major" placeholder="专业(模糊)" style="width: 130px" allow-clear />
        <a-select v-model:value="filters.status" placeholder="学籍状态" style="width: 120px" allow-clear
          :options="['在读', '休学', '退学', '毕业'].map((s) => ({ value: s, label: s }))" />
        <a-button type="primary" @click="search">
          <template #icon><SearchOutlined /></template>
          查询
        </a-button>
        <a-button @click="resetFilters">
          <template #icon><ReloadOutlined /></template>
          重置
        </a-button>
        <div class="spacer" />
        <a-button @click="importOpen = true">
          <template #icon><UploadOutlined /></template>
          批量导入
        </a-button>
        <a-button type="primary" @click="openCreate">
          <template #icon><PlusOutlined /></template>
          新增学生
        </a-button>
      </div>

      <a-table :columns="columns" :data-source="rows" :loading="loading" row-key="id" :scroll="{ x: 1000 }"
        :pagination="pagination" @change="handleTableChange" size="middle" :sticky="{ offsetHeader: 112 }">
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'status'">
            <a-tag :color="STATUS_COLOR[record.status] || 'default'">{{ record.status }}</a-tag>
          </template>
          <template v-else-if="column.key === 'action'">
            <a-space>
              <a-button size="small" type="link" @click="openEdit(record)">编辑</a-button>
              <a-button size="small" type="link" :disabled="record.status === '退学' || record.status === '毕业'"
                @click="openStatusChange(record)">状态变更</a-button>
            </a-space>
          </template>
        </template>
      </a-table>
    </a-card>

    <StudentForm v-model:open="formOpen" :mode="formMode" :student="formTarget" @saved="onFormSaved" />

    <a-modal v-model:open="statusOpen" title="学籍状态变更" :ok-button-props="{ disabled: !statusValue }"
      @ok="confirmStatusChange">
      <a-alert v-if="statusTarget && statusTarget.status === '在读'" type="warning" show-icon
        message="退学/毕业将同步禁用该学生账户;休学不禁用账户,但选课将被拒绝。" class="status-tip" />
      <a-alert v-else-if="statusTarget" type="info" show-icon message="休学学生可复学(在读)或退学;在读学生可休学、退学或毕业。"
        class="status-tip" />
      <div class="status-row">
        <span class="status-label">当前状态</span>
        <a-tag :color="STATUS_COLOR[statusTarget?.status]">{{ statusTarget?.status }}</a-tag>
        <span class="status-label">变更为</span>
        <a-select v-model:value="statusValue" style="width: 160px" placeholder="选择目标状态"
          :options="(STATUS_OPTIONS[statusTarget?.status] || []).map((s) => ({ value: s, label: s }))" />
      </div>
    </a-modal>

    <ImportDialog v-model:open="importOpen" @imported="onImported" />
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

.status-tip {
  margin-bottom: 16px;
}

.status-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.status-label {
  color: rgba(0, 0, 0, 0.65);
}
</style>
