<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { Modal, message } from 'ant-design-vue'
import { PlusOutlined, ReloadOutlined } from '@ant-design/icons-vue'
import {
  createCollege,
  createMajor,
  deleteCollege,
  deleteMajor,
  listColleges,
  listMajors,
  updateCollege,
  updateMajor,
} from '../../api/master'

const activeTab = ref('colleges')

// 学院
const collegeLoading = ref(false)
const collegeRows = ref([])
const collegeOpen = ref(false)
const collegeMode = ref('create')
const collegeTarget = ref(null)
const collegeFormRef = ref()
const collegeForm = reactive({ collegeNo: '', name: '' })
const collegeRules = {
  collegeNo: [
    { required: true, message: '请输入学院号' },
    { pattern: /^\d{2}$/, message: '学院号为 2 位数字(00 为校级教务处)' },
  ],
  name: [
    { required: true, message: '请输入学院名称' },
    { max: 100, message: '名称长度不能超过100' },
  ],
}

// 专业
const majorLoading = ref(false)
const majorRows = ref([])
const majorFilters = reactive({ collegeId: undefined })
const majorPagination = reactive({
  current: 1,
  pageSize: 10,
  total: 0,
  showSizeChanger: true,
  showTotal: (total) => `共 ${total} 条`,
})
const majorOpen = ref(false)
const majorMode = ref('create')
const majorTarget = ref(null)
const majorFormRef = ref()
const majorForm = reactive({ majorNo: '', name: '', moeCode: '', collegeId: undefined })
const majorRules = {
  majorNo: [
    { required: true, message: '请输入专业号' },
    { pattern: /^\d{4}$/, message: '专业号=学院号(2位)+院内序号(2位),共 4 位数字' },
  ],
  name: [
    { required: true, message: '请输入专业名称' },
    { max: 100, message: '名称长度不能超过100' },
  ],
  moeCode: [
    { required: true, message: '请输入教育部标准专业代码' },
    { max: 10, message: '代码长度不能超过10' },
  ],
  collegeId: [{ required: true, message: '请选择所属学院' }],
}

const collegeColumns = [
  { title: '学院号', dataIndex: 'collegeNo', key: 'collegeNo', width: 100 },
  { title: '名称', dataIndex: 'name', key: 'name' },
  { title: '类型', dataIndex: 'type', key: 'type', width: 110 },
  { title: '操作', key: 'action', width: 150 },
]

const majorColumns = [
  { title: '专业号', dataIndex: 'majorNo', key: 'majorNo', width: 100 },
  { title: '专业名称', dataIndex: 'name', key: 'name' },
  { title: '教育部代码', dataIndex: 'moeCode', key: 'moeCode', width: 130 },
  { title: '所属学院', key: 'collegeName', width: 150 },
  { title: '操作', key: 'action', width: 150 },
]

// 主数据为种子维护的数据,删除仅在无引用时允许;引用校验提示由后端返回
const collegeOptions = computed(() =>
  collegeRows.value
    .filter((c) => c.type !== '教务处')
    .map((c) => ({ value: c.id, label: `${c.collegeNo} ${c.name}` })),
)

const collegeNameById = computed(() => {
  const map = {}
  collegeRows.value.forEach((c) => {
    map[c.id] = c.name
  })
  return map
})

onMounted(() => {
  fetchColleges()
  fetchMajors()
})

async function fetchColleges() {
  collegeLoading.value = true
  try {
    const data = await listColleges()
    collegeRows.value = data.items || data || []
  } catch {
    // 拦截器统一提示
  } finally {
    collegeLoading.value = false
  }
}

async function fetchMajors() {
  majorLoading.value = true
  try {
    const params = { page: majorPagination.current, size: majorPagination.pageSize }
    if (majorFilters.collegeId) params.collegeId = majorFilters.collegeId
    const data = await listMajors(params)
    majorRows.value = data.items || []
    majorPagination.total = data.total || 0
  } catch {
    // 拦截器统一提示
  } finally {
    majorLoading.value = false
  }
}

function handleMajorTableChange(page) {
  majorPagination.current = page.current
  majorPagination.pageSize = page.pageSize
  fetchMajors()
}

function openCollegeCreate() {
  collegeMode.value = 'create'
  collegeTarget.value = null
  collegeForm.collegeNo = ''
  collegeForm.name = ''
  collegeOpen.value = true
}

function openCollegeEdit(record) {
  collegeMode.value = 'edit'
  collegeTarget.value = record
  collegeForm.collegeNo = record.collegeNo
  collegeForm.name = record.name
  collegeOpen.value = true
}

async function submitCollege() {
  try {
    await collegeFormRef.value.validate()
  } catch {
    return
  }
  const payload = { collegeNo: collegeForm.collegeNo, name: collegeForm.name }
  try {
    if (collegeMode.value === 'edit') {
      await updateCollege(collegeTarget.value.id, payload)
      message.success('学院已更新')
    } else {
      await createCollege(payload)
      message.success('学院已创建')
    }
    collegeOpen.value = false
    fetchColleges()
  } catch {
    // 拦截器统一提示
  }
}

function confirmDeleteCollege(record) {
  Modal.confirm({
    title: '确认删除学院?',
    content: `${record.collegeNo} ${record.name}。存在专业或教师引用时将被拒绝。`,
    okText: '删除',
    okType: 'danger',
    onOk: async () => {
      try {
        await deleteCollege(record.id)
        message.success('学院已删除')
        fetchColleges()
      } catch {
        // 拦截器统一提示
      }
    },
  })
}

function openMajorCreate() {
  majorMode.value = 'create'
  majorTarget.value = null
  majorForm.majorNo = ''
  majorForm.name = ''
  majorForm.moeCode = ''
  majorForm.collegeId = majorFilters.collegeId || undefined
  majorOpen.value = true
}

function openMajorEdit(record) {
  majorMode.value = 'edit'
  majorTarget.value = record
  majorForm.majorNo = record.majorNo
  majorForm.name = record.name
  majorForm.moeCode = record.moeCode
  majorForm.collegeId = record.collegeId
  majorOpen.value = true
}

async function submitMajor() {
  try {
    await majorFormRef.value.validate()
  } catch {
    return
  }
  const payload = {
    majorNo: majorForm.majorNo,
    name: majorForm.name,
    moeCode: majorForm.moeCode,
    collegeId: majorForm.collegeId,
  }
  try {
    if (majorMode.value === 'edit') {
      await updateMajor(majorTarget.value.id, payload)
      message.success('专业已更新')
    } else {
      await createMajor(payload)
      message.success('专业已创建')
    }
    majorOpen.value = false
    fetchMajors()
    fetchColleges()
  } catch {
    // 拦截器统一提示
  }
}

function confirmDeleteMajor(record) {
  Modal.confirm({
    title: '确认删除专业?',
    content: `${record.majorNo} ${record.name}。存在学生或课程引用时将被拒绝。`,
    okText: '删除',
    okType: 'danger',
    onOk: async () => {
      try {
        await deleteMajor(record.id)
        message.success('专业已删除')
        fetchMajors()
      } catch {
        // 拦截器统一提示
      }
    },
  })
}
</script>

<template>
  <div class="page">
    <a-card>
      <a-tabs v-model:active-key="activeTab">
        <a-tab-pane key="colleges" tab="学院管理">
          <div class="toolbar">
            <a-button type="primary" @click="openCollegeCreate">
              <template #icon><PlusOutlined /></template>
              新增学院
            </a-button>
            <a-button @click="fetchColleges">
              <template #icon><ReloadOutlined /></template>
              刷新
            </a-button>
          </div>
          <a-table :columns="collegeColumns" :data-source="collegeRows" :loading="collegeLoading" row-key="id"
            :pagination="false" size="middle">
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'collegeNo'">
                <a-tag :color="record.type === '教务处' ? 'purple' : 'blue'">{{ record.collegeNo }}</a-tag>
              </template>
              <template v-else-if="column.key === 'action'">
                <a-space>
                  <a-button size="small" type="link" @click="openCollegeEdit(record)">编辑</a-button>
                  <a-button size="small" type="link" danger @click="confirmDeleteCollege(record)">删除</a-button>
                </a-space>
              </template>
            </template>
          </a-table>
        </a-tab-pane>

        <a-tab-pane key="majors" tab="专业管理">
          <div class="toolbar">
            <a-select v-model:value="majorFilters.collegeId" placeholder="按学院筛选" style="width: 200px" allow-clear
              :options="collegeOptions" @change="() => { majorPagination.current = 1; fetchMajors() }" />
            <a-button type="primary" @click="openMajorCreate">
              <template #icon><PlusOutlined /></template>
              新增专业
            </a-button>
            <div class="spacer" />
            <span class="tip">专业号 = 学院号(2位) + 院内序号(2位);教育部代码为对照列</span>
          </div>
          <a-table :columns="majorColumns" :data-source="majorRows" :loading="majorLoading" row-key="id"
            :pagination="majorPagination" @change="handleMajorTableChange" size="middle">
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'collegeName'">
                {{ collegeNameById[record.collegeId] || record.collegeId }}
              </template>
              <template v-else-if="column.key === 'action'">
                <a-space>
                  <a-button size="small" type="link" @click="openMajorEdit(record)">编辑</a-button>
                  <a-button size="small" type="link" danger @click="confirmDeleteMajor(record)">删除</a-button>
                </a-space>
              </template>
            </template>
          </a-table>
        </a-tab-pane>
      </a-tabs>
    </a-card>

    <a-modal v-model:open="collegeOpen" :title="collegeMode === 'edit' ? '编辑学院' : '新增学院'" @ok="submitCollege">
      <a-form ref="collegeFormRef" layout="vertical" :model="collegeForm" :rules="collegeRules">
        <a-form-item label="学院号" name="collegeNo">
          <a-input v-model:value="collegeForm.collegeNo" :disabled="collegeMode === 'edit'"
            placeholder="2 位数字;00 为校级教务处" />
        </a-form-item>
        <a-form-item label="学院名称" name="name">
          <a-input v-model:value="collegeForm.name" placeholder="如 计算机学院" />
        </a-form-item>
      </a-form>
    </a-modal>

    <a-modal v-model:open="majorOpen" :title="majorMode === 'edit' ? '编辑专业' : '新增专业'" @ok="submitMajor">
      <a-form ref="majorFormRef" layout="vertical" :model="majorForm" :rules="majorRules">
        <a-form-item label="专业号" name="majorNo">
          <a-input v-model:value="majorForm.majorNo" :disabled="majorMode === 'edit'"
            placeholder="学院号(2位)+院内序号(2位),如 0101" />
        </a-form-item>
        <a-form-item label="专业名称" name="name">
          <a-input v-model:value="majorForm.name" placeholder="如 计算机科学与技术" />
        </a-form-item>
        <a-form-item label="教育部标准代码" name="moeCode">
          <a-input v-model:value="majorForm.moeCode" placeholder="如 080901、080910T" />
        </a-form-item>
        <a-form-item label="所属学院" name="collegeId">
          <a-select v-model:value="majorForm.collegeId" :options="collegeOptions" placeholder="选择学院" />
        </a-form-item>
      </a-form>
    </a-modal>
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

.tip {
  color: rgba(0, 0, 0, 0.45);
  font-size: 12px;
}
</style>
