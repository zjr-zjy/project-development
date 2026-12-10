<template>
  <a-card :bordered="false">
    <div class="toolbar">
      <div class="filters">
        <a-select
          v-model:value="filters.campus"
          :options="campusOptions"
          placeholder="校区"
          allow-clear
          style="width: 110px"
          @change="search"
        />
        <a-select
          v-model:value="filters.building"
          :options="buildingOptions"
          placeholder="楼栋"
          allow-clear
          show-search
          option-filter-prop="label"
          style="width: 110px"
          @change="search"
        />
        <a-select
          v-model:value="filters.venueType"
          :options="typeOptions"
          placeholder="场地类型"
          allow-clear
          style="width: 110px"
          @change="search"
        />
        <a-input-number
          v-model:value="filters.minCapacity"
          placeholder="容量下限"
          :min="1"
          style="width: 110px"
        />
        <a-select
          v-model:value="filters.status"
          :options="statusOptions"
          placeholder="状态"
          allow-clear
          style="width: 100px"
          @change="search"
        />
        <a-button type="primary" @click="search">查询</a-button>
        <a-button @click="resetFilters">重置</a-button>
      </div>
      <a-button type="primary" @click="openCreate">
        <template #icon><PlusOutlined /></template>
        新增场地
      </a-button>
    </div>

    <a-table
      row-key="venueId"
      :columns="columns"
      :data-source="rows"
      :loading="loading"
      :pagination="pagination"
      :scroll="{ x: 1050 }"
      @change="handleTableChange"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'campus'">
          {{ CAMPUS_LABEL[record.campus] || record.campus }}
        </template>
        <template v-else-if="column.key === 'buildingType'">
          {{ BUILDING_TYPE_LABEL[record.buildingType] || record.buildingType }}
        </template>
        <template v-else-if="column.key === 'venueType'">
          <a-tag :color="record.venueType === 'TEACH' ? 'blue' : 'green'">
            {{ VENUE_TYPE_LABEL[record.venueType] || record.venueType }}
          </a-tag>
        </template>
        <template v-else-if="column.key === 'status'">
          <a-badge :status="record.status === '可用' ? 'success' : 'error'" :text="record.status" />
        </template>
        <template v-else-if="column.key === 'action'">
          <a-space>
            <a-button type="link" size="small" @click="openEdit(record)">编辑</a-button>
            <a-button
              type="link"
              size="small"
              :danger="record.status === '可用'"
              @click="toggleStatus(record)"
            >
              {{ record.status === '可用' ? '停用' : '启用' }}
            </a-button>
            <a-button type="link" size="small" danger @click="confirmDelete(record)">删除</a-button>
          </a-space>
        </template>
      </template>
    </a-table>

    <!-- 新增场地:校区/楼型/楼层/房间序/类型全部由编号推导,仅编号/名称/容量入参 -->
    <a-modal
      v-model:open="createOpen"
      title="新增场地"
      ok-text="创建"
      cancel-text="取消"
      :confirm-loading="saving"
      @ok="submitCreate"
    >
      <a-form
        ref="createFormRef"
        :model="createForm"
        :rules="createRules"
        layout="vertical"
        style="margin-top: 12px"
      >
        <a-form-item label="场地编号" name="venueId">
          <a-input v-model:value="createForm.venueId" placeholder="楼栋号4位+楼层1位+房间序2位,如 GJ01-302" />
        </a-form-item>
        <a-form-item label="场地名称" name="venueName">
          <a-input v-model:value="createForm.venueName" placeholder="选填,默认取编号" />
        </a-form-item>
        <a-form-item label="容量" name="capacity">
          <a-input-number v-model:value="createForm.capacity" :min="1" :max="999" style="width: 100%" />
        </a-form-item>
        <a-alert
          type="info"
          show-icon
          message="校区/楼型/楼层/房间序/场地类型由编号与楼栋清单推导:楼栋须在 16 栋清单内,楼层不超该栋层数,否则返回参数非法。"
        />
      </a-form>
    </a-modal>

    <!-- 编辑场地:编号不可修改,仅名称与容量 -->
    <a-modal
      v-model:open="editOpen"
      title="编辑场地"
      ok-text="保存"
      cancel-text="取消"
      :confirm-loading="saving"
      @ok="submitEdit"
    >
      <a-descriptions v-if="editTarget" size="small" :column="1" style="margin-top: 12px">
        <a-descriptions-item label="编号(不可修改)">{{ editTarget.venueId }}</a-descriptions-item>
      </a-descriptions>
      <a-form
        ref="editFormRef"
        :model="editForm"
        :rules="editRules"
        layout="vertical"
      >
        <a-form-item label="场地名称" name="venueName">
          <a-input v-model:value="editForm.venueName" />
        </a-form-item>
        <a-form-item label="容量" name="capacity">
          <a-input-number v-model:value="editForm.capacity" :min="1" :max="999" style="width: 100%" />
        </a-form-item>
      </a-form>
    </a-modal>
  </a-card>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { Modal, message } from 'ant-design-vue'
import { PlusOutlined } from '@ant-design/icons-vue'
import {
  changeVenueStatus,
  createVenue,
  deleteVenue,
  listVenues,
  updateVenue,
} from '../../api/venue'

const CAMPUS_LABEL = { G: '鼓山', B: '旗山北', N: '旗山南' }
const BUILDING_TYPE_LABEL = { J: '教学楼', S: '实验楼' }
const VENUE_TYPE_LABEL = { TEACH: '教室', LAB: '实验室' }

// 楼栋清单(VenueService BUILDING_FLOORS 同源,16 栋)
const BUILDINGS = [
  'GJ01', 'GS01', 'BJ01', 'BJ02', 'BJ03', 'BJ04', 'BJ05',
  'BS01', 'BS02', 'BS03', 'NJ01', 'NJ02', 'NJ03', 'NJ04', 'NS01', 'NS02',
]

const campusOptions = Object.entries(CAMPUS_LABEL).map(([value, label]) => ({ value, label }))
const buildingOptions = BUILDINGS.map((code) => ({ value: code, label: code }))
const typeOptions = [
  { value: 'TEACH', label: '教室' },
  { value: 'LAB', label: '实验室' },
]
const statusOptions = [
  { value: '可用', label: '可用' },
  { value: '停用', label: '停用' },
]

const loading = ref(false)
const rows = ref([])
const filters = reactive({
  campus: undefined,
  building: undefined,
  venueType: undefined,
  minCapacity: undefined,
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
  { title: '编号', dataIndex: 'venueId', width: 110 },
  { title: '名称', dataIndex: 'venueName', width: 150 },
  { title: '校区', key: 'campus', width: 90 },
  { title: '楼栋', dataIndex: 'buildingCode', width: 90 },
  { title: '楼型', key: 'buildingType', width: 90 },
  { title: '楼层', dataIndex: 'floor', width: 70 },
  { title: '类型', key: 'venueType', width: 90 },
  { title: '容量', dataIndex: 'capacity', width: 80 },
  { title: '状态', key: 'status', width: 90 },
  { title: '操作', key: 'action', width: 180 },
]

const createOpen = ref(false)
const saving = ref(false)
const createFormRef = ref()
const createForm = reactive({ venueId: '', venueName: '', capacity: undefined })
const createRules = {
  venueId: [
    { required: true, message: '请输入场地编号' },
    {
      pattern: /^[GBN][JS]\d{2}-[1-6]\d{2}$/,
      message: '编号格式:楼栋号4位+楼层1位+房间序2位,如 GJ01-302',
    },
  ],
  venueName: [{ max: 30, message: '名称不能超过 30 字' }],
  capacity: [{ required: true, message: '请输入容量' }],
}

const editOpen = ref(false)
const editFormRef = ref()
const editTarget = ref(null)
const editForm = reactive({ venueName: '', capacity: undefined })
const editRules = {
  venueName: [{ required: true, message: '请输入场地名称' }, { max: 30, message: '名称不能超过 30 字' }],
  capacity: [{ required: true, message: '请输入容量' }],
}

onMounted(fetchData)

async function fetchData() {
  loading.value = true
  try {
    const params = { page: pagination.current, size: pagination.pageSize }
    if (filters.campus) params.campus = filters.campus
    if (filters.building) params.building = filters.building
    if (filters.venueType) params.venueType = filters.venueType
    if (filters.minCapacity) params.minCapacity = filters.minCapacity
    if (filters.status) params.status = filters.status
    const data = await listVenues(params)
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
  filters.campus = undefined
  filters.building = undefined
  filters.venueType = undefined
  filters.minCapacity = undefined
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
  createForm.venueId = ''
  createForm.venueName = ''
  createForm.capacity = undefined
  createOpen.value = true
}

async function submitCreate() {
  try {
    await createFormRef.value.validate()
  } catch {
    return
  }
  saving.value = true
  try {
    await createVenue({
      venueId: createForm.venueId.trim(),
      venueName: createForm.venueName.trim() || undefined,
      capacity: createForm.capacity,
    })
    message.success('场地创建成功')
    createOpen.value = false
    pagination.current = 1
    fetchData()
  } catch {
    // 错误提示由 axios 拦截器统一处理
  } finally {
    saving.value = false
  }
}

function openEdit(record) {
  editTarget.value = record
  editForm.venueName = record.venueName
  editForm.capacity = record.capacity
  editOpen.value = true
}

async function submitEdit() {
  try {
    await editFormRef.value.validate()
  } catch {
    return
  }
  saving.value = true
  try {
    await updateVenue(editTarget.value.venueId, {
      venueName: editForm.venueName.trim(),
      capacity: editForm.capacity,
    })
    message.success('场地已更新')
    editOpen.value = false
    fetchData()
  } catch {
    // 错误提示由 axios 拦截器统一处理
  } finally {
    saving.value = false
  }
}

function toggleStatus(record) {
  const next = record.status === '可用' ? '停用' : '可用'
  Modal.confirm({
    title: `确认${next === '停用' ? '停用' : '启用'}场地「${record.venueId}」?`,
    content: next === '停用' ? '停用后该场地不可排课与预约。' : '',
    okText: next === '停用' ? '停用' : '启用',
    okType: next === '停用' ? 'danger' : 'primary',
    cancelText: '取消',
    onOk: async () => {
      await changeVenueStatus(record.venueId, { status: next })
      message.success(`场地已${next}`)
      fetchData()
    },
  })
}

function confirmDelete(record) {
  Modal.confirm({
    title: `确认删除场地「${record.venueId}」?`,
    content: '删除为物理删除,已被排课引用的场地不可删除。',
    okText: '删除',
    okType: 'danger',
    cancelText: '取消',
    onOk: async () => {
      await deleteVenue(record.venueId)
      message.success('场地已删除')
      fetchData()
    },
  })
}
</script>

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
