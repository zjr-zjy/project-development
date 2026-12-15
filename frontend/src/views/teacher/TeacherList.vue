<script setup>
import { onMounted, reactive, ref } from 'vue'
import { Modal, message } from 'ant-design-vue'
import { PlusOutlined, ReloadOutlined, SearchOutlined } from '@ant-design/icons-vue'
import { changeTeacherStatus, listTeachers, updateTeacherQualification } from '../../api/teacher'
import TeacherForm from './TeacherForm.vue'

const STATUS_COLOR = { 在职: 'green', 停用: 'red' }

const loading = ref(false)
const rows = ref([])
const filters = reactive({
  teacherNo: '',
  name: '',
  department: '',
  title: '',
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
  { title: '工号', dataIndex: 'teacherNo', key: 'teacherNo', width: 150 },
  { title: '姓名', dataIndex: 'name', key: 'name', width: 100 },
  { title: '性别', dataIndex: 'gender', key: 'gender', width: 70 },
  { title: '职称', dataIndex: 'title', key: 'title', width: 110 },
  { title: '学院', dataIndex: 'collegeName', key: 'collegeName', width: 130 },
  { title: '院系', dataIndex: 'department', key: 'department' },
  { title: '任教资格', dataIndex: 'qualification', key: 'qualification', ellipsis: true },
  { title: '手机号', dataIndex: 'phoneMasked', key: 'phoneMasked', width: 130 },
  { title: '状态', dataIndex: 'status', key: 'status', width: 90 },
  { title: '操作', key: 'action', width: 220 },
]

const formOpen = ref(false)
const formMode = ref('create')
const formTarget = ref(null)

// 资格维护弹窗
const qualOpen = ref(false)
const qualTarget = ref(null)
const qualValue = ref('')
const qualSaving = ref(false)

onMounted(fetchData)

async function fetchData() {
  loading.value = true
  try {
    const params = { page: pagination.current, size: pagination.pageSize }
    if (filters.teacherNo.trim()) params.teacherNo = filters.teacherNo.trim()
    if (filters.name.trim()) params.name = filters.name.trim()
    if (filters.department.trim()) params.department = filters.department.trim()
    if (filters.title.trim()) params.title = filters.title.trim()
    if (filters.status) params.status = filters.status
    const data = await listTeachers(params)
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
  filters.teacherNo = ''
  filters.name = ''
  filters.department = ''
  filters.title = ''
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

function toggleStatus(record) {
  const target = record.status === '在职' ? '停用' : '在职'
  const hint = target === '停用' ? '停用后该教师不再出现在任课教师候选列表,历史课程与成绩保留。' : '恢复后可重新作为任课教师候选。'
  Modal.confirm({
    title: `确认${target === '停用' ? '停用' : '恢复'}教师?`,
    content: `${record.name}(${record.teacherNo})。${hint}`,
    okText: '确认',
    cancelText: '取消',
    onOk: async () => {
      try {
        await changeTeacherStatus(record.id, { status: target })
        message.success(target === '停用' ? '教师已停用' : '教师已恢复在职')
        fetchData()
      } catch {
        // 3003 等由拦截器统一提示
      }
    },
  })
}

function openQualification(record) {
  qualTarget.value = record
  qualValue.value = record.qualification || ''
  qualOpen.value = true
}

async function saveQualification() {
  if (!qualValue.value.trim()) {
    message.warning('任教资格说明不能为空')
    return
  }
  qualSaving.value = true
  try {
    await updateTeacherQualification(qualTarget.value.id, { qualification: qualValue.value.trim() })
    message.success('任教资格已更新')
    qualOpen.value = false
    fetchData()
  } catch {
    // 拦截器统一提示
  } finally {
    qualSaving.value = false
  }
}
</script>

<template>
  <div class="page">
    <a-card>
      <div class="toolbar">
        <a-input v-model:value="filters.teacherNo" placeholder="工号(精确)" style="width: 140px" allow-clear />
        <a-input v-model:value="filters.name" placeholder="姓名(模糊)" style="width: 130px" allow-clear />
        <a-input v-model:value="filters.department" placeholder="院系(模糊)" style="width: 140px" allow-clear />
        <a-input v-model:value="filters.title" placeholder="职称(模糊)" style="width: 120px" allow-clear />
        <a-select v-model:value="filters.status" placeholder="状态" style="width: 110px" allow-clear
          :options="['在职', '停用'].map((s) => ({ value: s, label: s }))" />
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
          新增教师
        </a-button>
      </div>

      <a-table :columns="columns" :data-source="rows" :loading="loading" row-key="id"
        :pagination="pagination" @change="handleTableChange" size="middle" :scroll="{ x: 1080 }" :sticky="{ offsetHeader: 112 }">
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'status'">
            <a-tag :color="STATUS_COLOR[record.status] || 'default'">{{ record.status }}</a-tag>
          </template>
          <template v-else-if="column.key === 'action'">
            <a-space>
              <a-button size="small" type="link" @click="openEdit(record)">编辑</a-button>
              <a-button size="small" type="link" @click="openQualification(record)">资格</a-button>
              <a-button size="small" type="link" :danger="record.status === '在职'" @click="toggleStatus(record)">
                {{ record.status === '在职' ? '停用' : '恢复' }}
              </a-button>
            </a-space>
          </template>
        </template>
      </a-table>
    </a-card>

    <TeacherForm v-model:open="formOpen" :mode="formMode" :teacher="formTarget" @saved="onFormSaved" />

    <a-modal v-model:open="qualOpen" title="任教资格维护" :confirm-loading="qualSaving" ok-text="保存"
      @ok="saveQualification">
      <p class="qual-target">{{ qualTarget?.name }}({{ qualTarget?.teacherNo }})</p>
      <a-textarea v-model:value="qualValue" :rows="4" :maxlength="200" show-count
        placeholder="任教范围或专业方向说明,≤200 字" />
      <p class="qual-hint">首期为文本说明,不做课程级强校验;课程与教师的对应关系以课程记录中的任课教师为准。</p>
    </a-modal>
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

.qual-target {
  font-weight: 600;
}

.qual-hint {
  color: rgba(0, 0, 0, 0.45);
  font-size: 12px;
  margin-top: 8px;
}
</style>
