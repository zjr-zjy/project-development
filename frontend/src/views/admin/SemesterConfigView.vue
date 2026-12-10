<template>
  <a-card :bordered="false">
    <div class="toolbar">
      <div class="filters">
        <span class="desc">学期节次时间映射驱动课表渲染与排课校验(C-09),学期主数据请到「主数据」维护。</span>
      </div>
      <a-button type="primary" @click="openCreate">
        <template #icon><PlusOutlined /></template>
        新增学期配置
      </a-button>
    </div>

    <a-table
      row-key="id"
      :columns="columns"
      :data-source="rows"
      :loading="loading"
      :pagination="pagination"
      @change="handleTableChange"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'sections'">
          {{ (record.sections || []).length }} 节
        </template>
        <template v-else-if="column.key === 'overview'">
          {{ overview(record.sections) }}
        </template>
        <template v-else-if="column.key === 'action'">
          <a-space>
            <a-button type="link" size="small" @click="openEdit(record)">编辑映射</a-button>
            <a-button type="link" size="small" danger @click="confirmDelete(record)">删除</a-button>
          </a-space>
        </template>
      </template>
    </a-table>

    <!-- 新增:仅填学期码,省略节次映射时后端采用默认 10 节(5 大节 x 2 小节);学期码须已存在于学期主数据(4012) -->
    <a-modal
      v-model:open="createOpen"
      title="新增学期配置"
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
        <a-form-item label="学期码" name="semesterCode">
          <a-input v-model:value="createForm.semesterCode" placeholder="须与学期主数据一致,如 2026-1" />
        </a-form-item>
        <a-alert
          type="info"
          show-icon
          message="节次映射省略时使用系统默认:每天 10 节(08:00 起 45 分钟制,含午休/晚餐空隙)。创建后可用「编辑映射」自定义各节起止时间。"
        />
      </a-form>
    </a-modal>

    <!-- 编辑:仅节次时间映射可改,学期码不可修改 -->
    <a-modal
      v-model:open="editOpen"
      title="编辑节次映射"
      ok-text="保存"
      cancel-text="取消"
      :confirm-loading="saving"
      width="560px"
      @ok="submitEdit"
    >
      <a-descriptions v-if="editTarget" size="small" :column="1" style="margin-top: 12px">
        <a-descriptions-item label="学期码(不可修改)">{{ editTarget.semesterCode }}</a-descriptions-item>
      </a-descriptions>
      <div class="section-rows">
        <div v-for="(row, index) in editRows" :key="index" class="section-row">
          <span class="row-no">第 {{ row.no }} 节</span>
          <a-time-picker
            v-model:value="row.startTime"
            format="HH:mm"
            value-format="HH:mm"
            :allow-clear="false"
            placeholder="开始"
          />
          <span class="range-sep">-</span>
          <a-time-picker
            v-model:value="row.endTime"
            format="HH:mm"
            value-format="HH:mm"
            :allow-clear="false"
            placeholder="结束"
          />
          <a-button type="link" size="small" danger :disabled="editRows.length <= 1" @click="removeRow(index)">
            移除
          </a-button>
        </div>
        <a-button type="dashed" block style="margin-top: 8px" @click="addRow">增加节次</a-button>
      </div>
      <a-alert
        style="margin-top: 12px"
        type="info"
        show-icon
        message="节次号 1~N 连续递增,结束须晚于开始,相邻节次不得重叠(允许空隙,如午休);违规返回参数非法。"
      />
    </a-modal>
  </a-card>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { Modal, message } from 'ant-design-vue'
import { PlusOutlined } from '@ant-design/icons-vue'
import {
  createSemesterConfig,
  deleteSemesterConfig,
  getSemesterConfig,
  listSemesterConfigs,
  updateSemesterConfig,
} from '../../api/semesterConfig'

const loading = ref(false)
const rows = ref([])
const pagination = reactive({
  current: 1,
  pageSize: 10,
  total: 0,
  showSizeChanger: true,
  showTotal: (total) => `共 ${total} 条`,
})

const columns = [
  { title: '学期码', dataIndex: 'semesterCode', width: 160 },
  { title: '节次数', key: 'sections', width: 90 },
  { title: '节次概览', key: 'overview' },
  { title: '操作', key: 'action', width: 180 },
]

const createOpen = ref(false)
const saving = ref(false)
const createFormRef = ref()
const createForm = reactive({ semesterCode: '' })
const createRules = {
  semesterCode: [
    { required: true, message: '请输入学期码' },
    { max: 20, message: '学期码长度不能超过 20' },
  ],
}

const editOpen = ref(false)
const editTarget = ref(null)
const editRows = ref([])

onMounted(fetchData)

async function fetchData() {
  loading.value = true
  try {
    const data = await listSemesterConfigs({ page: pagination.current, size: pagination.pageSize })
    rows.value = data.items || []
    pagination.total = data.total || 0
  } catch {
    // 错误提示由 axios 拦截器统一处理
  } finally {
    loading.value = false
  }
}

function overview(sections) {
  if (!sections || sections.length === 0) return '-'
  const first = sections[0]
  const last = sections[sections.length - 1]
  return `${first.startTime} ~ ${last.endTime},共 ${sections.length} 节`
}

function handleTableChange(page) {
  pagination.current = page.current
  pagination.pageSize = page.pageSize
  fetchData()
}

function openCreate() {
  createForm.semesterCode = ''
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
    await createSemesterConfig({ semesterCode: createForm.semesterCode.trim() })
    message.success('学期配置创建成功(默认 10 节映射)')
    createOpen.value = false
    pagination.current = 1
    fetchData()
  } catch {
    // 4012 学期主数据缺失/9000 重复配置由 axios 拦截器统一提示
  } finally {
    saving.value = false
  }
}

// 打开时拉详情最新值回填,PUT 以最新数据为基准(C-07 审查惯例)
async function openEdit(record) {
  editTarget.value = null
  editRows.value = []
  editOpen.value = true
  try {
    const detail = await getSemesterConfig(record.semesterCode)
    editTarget.value = detail
    editRows.value = (detail.sections || []).map((s) => ({ ...s }))
  } catch {
    editOpen.value = false
  }
}

function addRow() {
  const last = editRows.value[editRows.value.length - 1]
  editRows.value.push({ no: (last?.no || 0) + 1, startTime: undefined, endTime: undefined })
}

function removeRow(index) {
  editRows.value.splice(index, 1)
  editRows.value.forEach((row, i) => {
    row.no = i + 1
  })
}

async function submitEdit() {
  if (editRows.value.some((row) => !row.startTime || !row.endTime)) {
    message.warning('请完整填写各节起止时间')
    return
  }
  saving.value = true
  try {
    await updateSemesterConfig(editTarget.value.semesterCode, {
      sectionTimes: editRows.value.map((row) => ({
        no: row.no,
        startTime: row.startTime,
        endTime: row.endTime,
      })),
    })
    message.success('节次映射已更新')
    editOpen.value = false
    fetchData()
  } catch {
    // 9000 映射结构非法由 axios 拦截器统一提示
  } finally {
    saving.value = false
  }
}

function confirmDelete(record) {
  Modal.confirm({
    title: `确认删除学期「${record.semesterCode}」的节次配置?`,
    content: '删除为物理删除;已有排课引用该学期节次配置时,课表渲染与排课校验将受影响。',
    okText: '删除',
    okType: 'danger',
    cancelText: '取消',
    onOk: async () => {
      await deleteSemesterConfig(record.semesterCode)
      message.success('学期配置已删除')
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

.desc {
  color: #8c8c8c;
  font-size: 13px;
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
