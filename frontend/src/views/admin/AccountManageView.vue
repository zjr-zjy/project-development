<script setup>
import { onMounted, reactive, ref } from 'vue'
import { Modal, message } from 'ant-design-vue'
import { PlusOutlined, ReloadOutlined, SearchOutlined } from '@ant-design/icons-vue'
import {
  createAccount,
  listAccounts,
  resetAccountPassword,
  updateAccountStatus,
} from '../../api/account'
import { useUserStore } from '../../stores/user'

const ROLE_LABEL = { ADMIN: '管理员', TEACHER: '教师', STUDENT: '学生' }
const ROLE_COLOR = { ADMIN: 'blue', TEACHER: 'green', STUDENT: 'orange' }

const userStore = useUserStore()

const loading = ref(false)
const rows = ref([])
const filters = reactive({
  role: undefined,
  keyword: '',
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
  { title: '用户名', dataIndex: 'username', key: 'username' },
  { title: '显示名', dataIndex: 'displayName', key: 'displayName' },
  { title: '角色', dataIndex: 'role', key: 'role', width: 100 },
  { title: '关联ID', dataIndex: 'refId', key: 'refId', width: 100 },
  { title: '状态', dataIndex: 'status', key: 'status', width: 90 },
  { title: '最后登录', dataIndex: 'lastLoginAt', key: 'lastLoginAt', width: 180 },
  { title: '操作', key: 'action', width: 190 },
]

const createOpen = ref(false)
const createLoading = ref(false)
const createFormRef = ref()
const createForm = reactive({
  username: '',
  password: '',
  displayName: '',
})
const createRules = {
  username: [
    { required: true, message: '请输入用户名' },
    { max: 50, message: '用户名长度不能超过50' },
  ],
  password: [
    { required: true, message: '请输入初始密码' },
    { min: 8, max: 20, message: '密码长度 8-20 位' },
    { pattern: /^(?=.*[A-Za-z])(?=.*\d).+$/, message: '密码须同时包含字母和数字' },
  ],
  displayName: [{ max: 50, message: '显示名长度不能超过50' }],
}

const resetOpen = ref(false)
const resetLoading = ref(false)
const resetFormRef = ref()
const resetTarget = ref(null)
const resetForm = reactive({ newPassword: '' })
const resetRules = {
  newPassword: [
    { required: true, message: '请输入新密码' },
    { min: 8, max: 20, message: '密码长度 8-20 位' },
    { pattern: /^(?=.*[A-Za-z])(?=.*\d).+$/, message: '密码须同时包含字母和数字' },
  ],
}

onMounted(fetchData)

async function fetchData() {
  loading.value = true
  try {
    const params = {
      page: pagination.current,
      size: pagination.pageSize,
    }
    if (filters.role) params.role = filters.role
    if (filters.status !== undefined && filters.status !== null) params.status = filters.status
    if (filters.keyword.trim()) params.keyword = filters.keyword.trim()
    const data = await listAccounts(params)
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
  filters.role = undefined
  filters.keyword = ''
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
  createForm.username = ''
  createForm.password = ''
  createForm.displayName = ''
  createOpen.value = true
}

async function submitCreate() {
  try {
    await createFormRef.value.validate()
  } catch {
    return
  }
  createLoading.value = true
  try {
    await createAccount({
      username: createForm.username.trim(),
      password: createForm.password,
      displayName: createForm.displayName.trim() || undefined,
      role: 'ADMIN',
    })
    message.success('管理员账户创建成功')
    createOpen.value = false
    pagination.current = 1
    fetchData()
  } catch {
    // 错误提示由 axios 拦截器统一处理
  } finally {
    createLoading.value = false
  }
}

function toggleStatus(record) {
  const next = record.status === 1 ? 0 : 1
  Modal.confirm({
    title: next === 0 ? `确认禁用账户「${record.username}」?` : `确认启用账户「${record.username}」?`,
    content: next === 0 ? '禁用后,该账户已登录的会话将在下一次请求时失效。' : '',
    okText: next === 0 ? '禁用' : '启用',
    okType: next === 0 ? 'danger' : 'primary',
    cancelText: '取消',
    onOk: async () => {
      await updateAccountStatus(record.id, {
        status: next,
        reason: next === 0 ? '管理员禁用' : '管理员启用',
      })
      message.success(next === 0 ? '账户已禁用' : '账户已启用')
      fetchData()
    },
  })
}

function openReset(record) {
  resetTarget.value = record
  resetForm.newPassword = ''
  resetOpen.value = true
}

async function submitReset() {
  try {
    await resetFormRef.value.validate()
  } catch {
    return
  }
  resetLoading.value = true
  try {
    await resetAccountPassword(resetTarget.value.id, {
      newPassword: resetForm.newPassword,
    })
    message.success('密码已重置,请通知用户尽快登录修改')
    resetOpen.value = false
  } catch {
    // 错误提示由 axios 拦截器统一处理
  } finally {
    resetLoading.value = false
  }
}

function formatTime(value) {
  return value || '-'
}

function isSelf(record) {
  return record.id === userStore.user?.userId
}
</script>

<template>
  <a-card :bordered="false">
    <div class="toolbar">
      <div class="filters">
        <a-select
          v-model:value="filters.role"
          placeholder="全部角色"
          allow-clear
          style="width: 130px"
          @change="search"
        >
          <a-select-option value="ADMIN">管理员</a-select-option>
          <a-select-option value="TEACHER">教师</a-select-option>
          <a-select-option value="STUDENT">学生</a-select-option>
        </a-select>
        <a-select
          v-model:value="filters.status"
          placeholder="全部状态"
          allow-clear
          style="width: 120px"
          @change="search"
        >
          <a-select-option :value="1">启用</a-select-option>
          <a-select-option :value="0">禁用</a-select-option>
        </a-select>
        <a-input
          v-model:value="filters.keyword"
          placeholder="用户名 / 姓名"
          allow-clear
          style="width: 200px"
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
      <a-button type="primary" @click="openCreate">
        <template #icon><PlusOutlined /></template>
        新建管理员
      </a-button>
    </div>

    <a-table
      row-key="id"
      :columns="columns"
      :data-source="rows"
      :loading="loading"
      :pagination="pagination"
      :scroll="{ x: 900 }"
      @change="handleTableChange"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'role'">
          <a-tag :color="ROLE_COLOR[record.role]">{{ ROLE_LABEL[record.role] || record.role }}</a-tag>
        </template>
        <template v-else-if="column.key === 'status'">
          <a-badge
            :status="record.status === 1 ? 'success' : 'default'"
            :text="record.status === 1 ? '启用' : '禁用'"
          />
        </template>
        <template v-else-if="column.key === 'lastLoginAt'">
          {{ formatTime(record.lastLoginAt) }}
        </template>
        <template v-else-if="column.key === 'refId'">
          {{ record.refId || '-' }}
        </template>
        <template v-else-if="column.key === 'action'">
          <a-space>
            <a-button
              v-if="!isSelf(record)"
              type="link"
              size="small"
              :danger="record.status === 1"
              @click="toggleStatus(record)"
            >
              {{ record.status === 1 ? '禁用' : '启用' }}
            </a-button>
            <a-button type="link" size="small" @click="openReset(record)">重置密码</a-button>
          </a-space>
        </template>
      </template>
    </a-table>

    <a-modal
      v-model:open="createOpen"
      title="新建管理员账户"
      ok-text="创建"
      cancel-text="取消"
      :confirm-loading="createLoading"
      @ok="submitCreate"
    >
      <a-form
        ref="createFormRef"
        :model="createForm"
        :rules="createRules"
        layout="vertical"
        style="margin-top: 12px"
      >
        <a-form-item label="用户名" name="username">
          <a-input v-model:value="createForm.username" placeholder="管理员登录名" />
        </a-form-item>
        <a-form-item label="初始密码" name="password">
          <a-input-password
            v-model:value="createForm.password"
            placeholder="8-20 位,须包含字母和数字"
          />
        </a-form-item>
        <a-form-item label="显示名" name="displayName">
          <a-input v-model:value="createForm.displayName" placeholder="选填,默认与用户名相同" />
        </a-form-item>
        <a-alert
          type="info"
          show-icon
          message="账户管理只创建管理员账户;学生/教师账户由学籍、教师模块建档时自动创建。"
        />
      </a-form>
    </a-modal>

    <a-modal
      v-model:open="resetOpen"
      :title="`重置密码 - ${resetTarget?.username || ''}`"
      ok-text="确认重置"
      cancel-text="取消"
      :confirm-loading="resetLoading"
      @ok="submitReset"
    >
      <a-form
        ref="resetFormRef"
        :model="resetForm"
        :rules="resetRules"
        layout="vertical"
        style="margin-top: 12px"
      >
        <a-form-item label="新密码" name="newPassword">
          <a-input-password
            v-model:value="resetForm.newPassword"
            placeholder="8-20 位,须包含字母和数字"
          />
        </a-form-item>
        <a-alert
          type="warning"
          show-icon
          message="重置后旧密码立即失效,请通过安全渠道把新密码告知用户。"
        />
      </a-form>
    </a-modal>
  </a-card>
</template>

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
