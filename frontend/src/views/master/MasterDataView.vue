<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { Modal, message } from 'ant-design-vue'
import { PlusOutlined, ReloadOutlined } from '@ant-design/icons-vue'
import {
  createCollege,
  createMajor,
  createSemester,
  deleteCollege,
  deleteMajor,
  deleteSemester,
  listColleges,
  listMajors,
  listSemesters,
  updateCollege,
  updateMajor,
  updateSemester,
} from '../../api/master'
import {
  createSemesterConfig,
  deleteSemesterConfigById,
  getSemesterConfig,
  listSemesterConfigs,
  updateSemesterConfigById,
} from '../../api/semesterConfig'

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
  { title: '教育部代码', dataIndex: 'moeCode', width: 130, key: 'moeCode' },
  { title: '所属学院', key: 'collegeName', width: 150 },
  { title: '操作', key: 'action', width: 150 },
]

// ===== 学期主数据(2026-12-15 走查拍板并入主数据页"学期维护"Tab,呼应学期配置 Tab 的预留文案):
// 起止日期/教学周/停课周完整 CRUD;编辑字段范围经拍板=名称/起止日期/教学周数/停课周次,
// examStartWeek 自动取教学周+1、isCurrent 编辑时保持原值(UI 不暴露,接口必填字段)
const semLoading = ref(false)
const semRows = ref([])
const semPagination = reactive({
  current: 1,
  pageSize: 10,
  total: 0,
  showSizeChanger: true,
  showTotal: (total) => `共 ${total} 条`,
})
const semColumns = [
  { title: '学期码', dataIndex: 'semesterCode', width: 140 },
  { title: '名称', dataIndex: 'name' },
  { title: '起始日期', dataIndex: 'startDate', width: 120 },
  { title: '结束日期', dataIndex: 'endDate', width: 120 },
  { title: '教学周数', dataIndex: 'teachingWeeks', width: 100 },
  { title: '停课周次', dataIndex: 'breakWeeks', width: 100 },
  { title: '当前学期', key: 'current', width: 100 },
  { title: '操作', key: 'action', width: 150 },
]
const semOpen = ref(false)
const semMode = ref('create')
const semSaving = ref(false)
const semTarget = ref(null)
const semFormRef = ref()
const semForm = reactive({ semesterCode: '', name: '', dateRange: [], teachingWeeks: 16, breakWeeks: '' })
const semRules = {
  semesterCode: [
    { required: true, message: '请输入学期码' },
    { pattern: /^\d{4}-\d{4}-[12]$/, message: '学期码须为完整学年式,如 2026-2027-1' },
  ],
  name: [
    { required: true, message: '请输入学期名称' },
    { max: 100, message: '名称长度不能超过100' },
  ],
  dateRange: [{ required: true, message: '请选择学期起止日期' }],
  teachingWeeks: [{ required: true, message: '请填写教学周数' }],
}

async function fetchSemesters() {
  semLoading.value = true
  try {
    const data = await listSemesters({ page: semPagination.current, size: semPagination.pageSize })
    semRows.value = data.items || []
    semPagination.total = data.total || 0
  } catch {
    // 拦截器统一提示
  } finally {
    semLoading.value = false
  }
}

function handleSemTableChange(page) {
  semPagination.current = page.current
  semPagination.pageSize = page.pageSize
  fetchSemesters()
}

function openSemCreate() {
  semMode.value = 'create'
  semTarget.value = null
  semForm.semesterCode = ''
  semForm.name = ''
  semForm.dateRange = []
  semForm.teachingWeeks = 16
  semForm.breakWeeks = ''
  semOpen.value = true
}

function openSemEdit(record) {
  semMode.value = 'edit'
  semTarget.value = record
  semForm.semesterCode = record.semesterCode
  semForm.name = record.name
  // 起止日期为 ISO 字符串,直接以 [start, end] 回填区间选择器(valueFormat=YYYY-MM-DD)
  semForm.dateRange = [record.startDate, record.endDate]
  semForm.teachingWeeks = record.teachingWeeks
  semForm.breakWeeks = record.breakWeeks || ''
  semOpen.value = true
}

async function submitSem() {
  try {
    await semFormRef.value.validate()
  } catch {
    return
  }
  const [startDate, endDate] = semForm.dateRange || []
  if (!startDate || !endDate) {
    message.warning('请选择学期起止日期')
    return
  }
  // ISO 日期字符串字典序即日期序,前端先拦后端 CHECK 约束兜底
  if (endDate <= startDate) {
    message.warning('结束日期须晚于起始日期')
    return
  }
  const weeks = Number(semForm.teachingWeeks)
  const payload = {
    name: semForm.name,
    startDate,
    endDate,
    teachingWeeks: weeks,
    examStartWeek: weeks + 1,
    breakWeeks: (semForm.breakWeeks || '').trim() || null,
    isCurrent: semMode.value === 'edit' ? Boolean(semTarget.value.current) : false,
  }
  semSaving.value = true
  try {
    if (semMode.value === 'edit') {
      await updateSemester(semTarget.value.id, payload)
      message.success('学期已更新')
    } else {
      await createSemester({ ...payload, semesterCode: semForm.semesterCode })
      message.success('学期已创建')
    }
    semOpen.value = false
    fetchSemesters()
  } catch {
    // 拦截器统一提示(学期码重复/周次越界/引用保护等)
  } finally {
    semSaving.value = false
  }
}

function confirmDeleteSemester(record) {
  Modal.confirm({
    title: '确认删除学期?',
    content: `${record.semesterCode} ${record.name}。存在课程/排课/申请引用时将被拒绝。`,
    okText: '删除',
    okType: 'danger',
    onOk: async () => {
      try {
        await deleteSemester(record.id)
        message.success('学期已删除')
        fetchSemesters()
      } catch {
        // 拦截器统一提示
      }
    },
  })
}

// ===== 学期配置(2026-12-12 拍板并入主数据页第 3 Tab;节次映射可按学院差异化,初始状态一致) =====
const configLoading = ref(false)
const configRows = ref([])
const configPagination = reactive({
  current: 1,
  pageSize: 10,
  total: 0,
  showSizeChanger: true,
  showTotal: (total) => `共 ${total} 条`,
})
const configColumns = [
  { title: '学期码', dataIndex: 'semesterCode', width: 160 },
  { title: '适用学院', key: 'collegeName', width: 180 },
  { title: '节次数', key: 'sections', width: 90 },
  { title: '节次概览', key: 'overview' },
  { title: '操作', key: 'action', width: 180 },
]
const configCreateOpen = ref(false)
const configSaving = ref(false)
const configCreateFormRef = ref()
const configCreateForm = reactive({ semesterCode: '', collegeId: undefined })
const configCreateRules = {
  semesterCode: [
    { required: true, message: '请输入学期码' },
    { max: 20, message: '学期码长度不能超过 20' },
  ],
}
const configEditOpen = ref(false)
const configEditTarget = ref(null)
const configEditRows = ref([])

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
  fetchSemesters()
  fetchConfigs()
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

// ===== 学期配置:列表/新增/编辑映射/删除(按配置行 id 端点) =====
async function fetchConfigs() {
  configLoading.value = true
  try {
    const data = await listSemesterConfigs({
      page: configPagination.current,
      size: configPagination.pageSize,
    })
    configRows.value = data.items || []
    configPagination.total = data.total || 0
  } catch {
    // 拦截器统一提示
  } finally {
    configLoading.value = false
  }
}

function handleConfigTableChange(page) {
  configPagination.current = page.current
  configPagination.pageSize = page.pageSize
  fetchConfigs()
}

function configOverview(sections) {
  if (!sections || sections.length === 0) return '-'
  const first = sections[0]
  const last = sections[sections.length - 1]
  return `${first.startTime} ~ ${last.endTime},共 ${sections.length} 节`
}

function openConfigCreate() {
  configCreateForm.semesterCode = ''
  configCreateForm.collegeId = undefined
  configCreateOpen.value = true
}

async function submitConfigCreate() {
  try {
    await configCreateFormRef.value.validate()
  } catch {
    return
  }
  configSaving.value = true
  try {
    const payload = { semesterCode: configCreateForm.semesterCode.trim() }
    if (configCreateForm.collegeId) payload.collegeId = configCreateForm.collegeId
    await createSemesterConfig(payload)
    message.success(configCreateForm.collegeId
      ? '学期配置创建成功(该学院,默认 10 节映射)'
      : '学期配置创建成功(全局默认,默认 10 节映射)')
    configCreateOpen.value = false
    configPagination.current = 1
    fetchConfigs()
  } catch {
    // 4012 学期主数据缺失/9000 重复或学院缺失由 axios 拦截器统一提示
  } finally {
    configSaving.value = false
  }
}

// 打开时拉详情最新值回填,PUT 以最新数据为基准(C-07 审查惯例)
async function openConfigEdit(record) {
  configEditTarget.value = null
  configEditRows.value = []
  configEditOpen.value = true
  try {
    const detail = await getSemesterConfig(record.semesterCode, record.collegeId)
    configEditTarget.value = { ...record, detailSemesterCode: detail.semesterCode }
    configEditRows.value = (detail.sections || []).map((s) => ({ ...s }))
  } catch {
    configEditOpen.value = false
  }
}

function addConfigRow() {
  const last = configEditRows.value[configEditRows.value.length - 1]
  configEditRows.value.push({ no: (last?.no || 0) + 1, startTime: undefined, endTime: undefined })
}

function removeConfigRow(index) {
  configEditRows.value.splice(index, 1)
  configEditRows.value.forEach((row, i) => {
    row.no = i + 1
  })
}

async function submitConfigEdit() {
  if (configEditRows.value.some((row) => !row.startTime || !row.endTime)) {
    message.warning('请完整填写各节起止时间')
    return
  }
  configSaving.value = true
  try {
    await updateSemesterConfigById(configEditTarget.value.id, {
      sectionTimes: configEditRows.value.map((row) => ({
        no: row.no,
        startTime: row.startTime,
        endTime: row.endTime,
      })),
    })
    message.success('节次映射已更新')
    configEditOpen.value = false
    fetchConfigs()
  } catch {
    // 9000 映射结构非法由 axios 拦截器统一提示
  } finally {
    configSaving.value = false
  }
}

function confirmDeleteConfig(record) {
  Modal.confirm({
    title: `确认删除学期「${record.semesterCode}」${record.collegeId ? '该学院' : '全局默认'}的节次配置?`,
    content: '删除为物理删除;删除全局默认行后,既有课表渲染与排课校验将受影响(4012)。',
    okText: '删除',
    okType: 'danger',
    cancelText: '取消',
    onOk: async () => {
      try {
        await deleteSemesterConfigById(record.id)
        message.success('学期配置已删除')
        fetchConfigs()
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
        <a-tab-pane key="semesters" tab="学期维护">
          <div class="toolbar">
            <a-button type="primary" @click="openSemCreate">
              <template #icon><PlusOutlined /></template>
              新增学期
            </a-button>
            <a-button @click="fetchSemesters">
              <template #icon><ReloadOutlined /></template>
              刷新
            </a-button>
            <div class="spacer" />
            <span class="tip">
              学期起止日期与教学周驱动空教室查询换算、排课周次与课表渲染;当前学期全表唯一,由后端自动切换。
            </span>
          </div>
          <a-table :columns="semColumns" :data-source="semRows" :loading="semLoading" row-key="id"
            :pagination="semPagination" @change="handleSemTableChange" size="middle">
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'current'">
                <a-tag v-if="record.current" color="green">当前学期</a-tag>
                <span v-else>-</span>
              </template>
              <template v-else-if="column.key === 'breakWeeks'">
                {{ record.breakWeeks || '-' }}
              </template>
              <template v-else-if="column.key === 'action'">
                <a-space>
                  <a-button size="small" type="link" @click="openSemEdit(record)">编辑</a-button>
                  <a-button size="small" type="link" danger @click="confirmDeleteSemester(record)">删除</a-button>
                </a-space>
              </template>
            </template>
          </a-table>
        </a-tab-pane>
        <a-tab-pane key="semesterConfigs" tab="学期配置">
          <div class="toolbar">
            <span class="tip">
              学期节次时间映射驱动课表渲染与排课校验;全局默认行全学院共用,可按学院创建覆盖映射(初始均为默认 10 节)。
              学期起止日期/教学周到「学期维护」Tab 维护,学期码须已存在。
            </span>
            <div class="spacer" />
            <a-button type="primary" @click="openConfigCreate">新增学期配置</a-button>
          </div>
          <a-table
            row-key="id"
            :columns="configColumns"
            :data-source="configRows"
            :loading="configLoading"
            :pagination="configPagination"
            @change="handleConfigTableChange"
            size="middle"
          >
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'collegeName'">
                <a-tag v-if="!record.collegeId" color="blue">全局默认</a-tag>
                <span v-else>{{ record.collegeName || record.collegeId }}</span>
              </template>
              <template v-else-if="column.key === 'sections'">
                {{ (record.sections || []).length }} 节
              </template>
              <template v-else-if="column.key === 'overview'">
                {{ configOverview(record.sections) }}
              </template>
              <template v-else-if="column.key === 'action'">
                <a-space>
                  <a-button size="small" type="link" @click="openConfigEdit(record)">编辑映射</a-button>
                  <a-button size="small" type="link" danger @click="confirmDeleteConfig(record)">删除</a-button>
                </a-space>
              </template>
            </template>
          </a-table>
        </a-tab-pane>
      </a-tabs>
    </a-card>

    <!-- 新增学期配置:仅填学期码 + 可选适用学院(空=全局默认),省略节次映射时后端采用默认 10 节 -->
    <a-modal v-model:open="configCreateOpen" title="新增学期配置" ok-text="创建" cancel-text="取消"
      :confirm-loading="configSaving" @ok="submitConfigCreate">
      <a-form layout="vertical" :model="configCreateForm" :rules="configCreateRules" ref="configCreateFormRef">
        <a-form-item label="学期码" name="semesterCode">
          <a-input v-model:value="configCreateForm.semesterCode" placeholder="须与学期主数据一致,如 2026-2027-1" />
        </a-form-item>
        <a-form-item label="适用学院(不选=全局默认)" name="collegeId">
          <a-select v-model:value="configCreateForm.collegeId" :options="collegeOptions" placeholder="不选则为全局默认配置"
            allow-clear />
        </a-form-item>
        <a-alert
          type="info"
          show-icon
          message="节次映射省略时使用系统默认:每天 10 节(08:00 起 45 分钟制,含午休/晚餐空隙),各学院初始状态一致。创建后可用「编辑映射」自定义该学院各节起止时间。"
        />
      </a-form>
    </a-modal>

    <!-- 编辑节次映射:学期码与适用学院不可修改,仅节次时间可改 -->
    <a-modal v-model:open="configEditOpen" title="编辑节次映射" ok-text="保存" cancel-text="取消"
      :confirm-loading="configSaving" width="560px" @ok="submitConfigEdit">
      <a-descriptions v-if="configEditTarget" size="small" :column="1" style="margin-top: 12px">
        <a-descriptions-item label="学期码(不可修改)">{{ configEditTarget.semesterCode }}</a-descriptions-item>
        <a-descriptions-item label="适用学院(不可修改)">
          <a-tag v-if="!configEditTarget.collegeId" color="blue">全局默认</a-tag>
          <span v-else>{{ configEditTarget.collegeName || configEditTarget.collegeId }}</span>
        </a-descriptions-item>
      </a-descriptions>
      <div class="section-rows">
        <div v-for="(row, index) in configEditRows" :key="index" class="section-row">
          <span class="row-no">第 {{ row.no }} 节</span>
          <a-time-picker v-model:value="row.startTime" format="HH:mm" value-format="HH:mm" :allow-clear="false"
            placeholder="开始" />
          <span class="range-sep">-</span>
          <a-time-picker v-model:value="row.endTime" format="HH:mm" value-format="HH:mm" :allow-clear="false"
            placeholder="结束" />
          <a-button type="link" size="small" danger :disabled="configEditRows.length <= 1"
            @click="removeConfigRow(index)">移除</a-button>
        </div>
        <a-button type="dashed" block style="margin-top: 8px" @click="addConfigRow">增加节次</a-button>
      </div>
      <a-alert style="margin-top: 12px" type="info" show-icon
        message="节次号 1~10 连续递增,结束须晚于开始,相邻节次不得重叠(允许空隙,如午休);违规返回参数非法。" />
    </a-modal>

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
    <!-- 学期维护:新增/编辑共用弹窗;学期码创建后不可修改(编辑态禁用);
         编辑字段范围经拍板=名称/起止日期/教学周数/停课周次,考试周自动=教学周+1,当前学期保持原值 -->
    <a-modal v-model:open="semOpen" :title="semMode === 'edit' ? '编辑学期' : '新增学期'" ok-text="保存" cancel-text="取消"
      :confirm-loading="semSaving" @ok="submitSem">
      <a-form ref="semFormRef" layout="vertical" :model="semForm" :rules="semRules">
        <a-form-item label="学期码" name="semesterCode">
          <a-input v-model:value="semForm.semesterCode" :disabled="semMode === 'edit'"
            placeholder="完整学年式,如 2026-2027-1" />
        </a-form-item>
        <a-form-item label="学期名称" name="name">
          <a-input v-model:value="semForm.name" placeholder="如 2026-2027学年 第1学期" />
        </a-form-item>
        <a-form-item label="学期起止日期" name="dateRange">
          <a-range-picker v-model:value="semForm.dateRange" value-format="YYYY-MM-DD" style="width: 100%" />
        </a-form-item>
        <a-form-item label="教学周数" name="teachingWeeks">
          <a-input-number v-model:value="semForm.teachingWeeks" :min="1" :max="30" style="width: 160px" />
        </a-form-item>
        <a-form-item label="停课周次(可选)" name="breakWeeks">
          <a-input v-model:value="semForm.breakWeeks" placeholder="逗号分隔周次,如 10,11" />
        </a-form-item>
      </a-form>
      <a-alert type="info" show-icon
        message="考试周起始自动为教学周数+1;起始日期建议为周一(空教室查询按第 1 周周一换算具体日期);结束日期须晚于起始日期。" />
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

.section-rows {
  margin-top: 8px;
}

.section-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
}

.row-no {
  width: 64px;
  color: #595959;
  font-size: 13px;
}

.range-sep {
  margin: 0 2px;
}
</style>
