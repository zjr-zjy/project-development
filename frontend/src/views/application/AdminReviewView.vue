<template>
  <div>
    <a-card>
      <a-space style="margin-bottom: 12px" wrap>
        <a-select v-model:value="query.status" :options="statusOptions" placeholder="状态" style="width: 140px" allowClear @change="loadAll" />
        <a-select v-model:value="query.type" :options="typeOptions" placeholder="类型" style="width: 140px" allowClear @change="loadAll" />
        <a-button @click="loadAll">刷新</a-button>
      </a-space>
      <a-table
        :columns="columns"
        :data-source="data.items"
        :loading="loading"
        row-key="appId"
        :pagination="pagination"
        @change="onTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'type'">{{ typeLabel(record.type) }}</template>
          <template v-else-if="column.key === 'status'">
            <a-tag :color="statusColor(record.status)">{{ statusLabel(record.status) }}</a-tag>
          </template>
          <template v-else-if="column.key === 'createdAt'">{{ formatTime(record.createdAt) }}</template>
          <template v-else-if="column.key === 'action'">
            <a-space>
              <a-button size="small" @click="showDetail(record)">明细</a-button>
              <template v-if="record.status === 'PENDING'">
                <a-button size="small" type="primary" @click="openReview(record, 'APPROVE')">通过</a-button>
                <a-button size="small" danger @click="openReview(record, 'REJECT')">驳回</a-button>
              </template>
              <a-button
                v-if="record.type === 'M' && record.status === 'PENDING'"
                size="small"
                @click="viewAttachments(record)"
              >
                附件
              </a-button>
            </a-space>
          </template>
        </template>
      </a-table>
    </a-card>

    <!-- 明细弹窗 -->
    <a-modal v-model:open="detailOpen" title="申请明细" :footer="null" width="640px">
      <a-descriptions v-if="detailRecord" :column="1" size="small" bordered>
        <a-descriptions-item label="申请号">{{ detailRecord.appId }}</a-descriptions-item>
        <a-descriptions-item label="申请人工号">{{ detailRecord.applicantId }}</a-descriptions-item>
        <a-descriptions-item label="类型">{{ typeLabel(detailRecord.type) }}</a-descriptions-item>
        <a-descriptions-item label="状态">{{ statusLabel(detailRecord.status) }}</a-descriptions-item>
        <a-descriptions-item v-if="detailRecord.rejectReason" label="驳回原因">{{ detailRecord.rejectReason }}</a-descriptions-item>
        <a-descriptions-item label="申请内容">
          <pre class="payload-pre">{{ prettyPayload(detailRecord.payload) }}</pre>
        </a-descriptions-item>
      </a-descriptions>
    </a-modal>

    <!-- 审核弹窗 -->
    <a-modal v-model:open="reviewOpen" :title="reviewAction === 'APPROVE' ? '通过申请' : '驳回申请'" @ok="confirmReview" :confirm-loading="reviewing">
      <a-descriptions v-if="reviewRecord" :column="1" size="small" bordered style="margin-bottom: 12px">
        <a-descriptions-item label="申请号">{{ reviewRecord.appId }}</a-descriptions-item>
        <a-descriptions-item label="类型">{{ typeLabel(reviewRecord.type) }}</a-descriptions-item>
        <a-descriptions-item label="申请内容">
          <pre class="payload-pre">{{ prettyPayload(reviewRecord.payload) }}</pre>
        </a-descriptions-item>
      </a-descriptions>
      <a-alert
        v-if="reviewAction === 'APPROVE'"
        type="warning"
        show-icon
        message="通过后将立即执行副作用(建课/变更排课/场地占用/成绩回退/档案更新),失败将整体回滚保持待审核。"
        style="margin-bottom: 12px"
      />
      <a-form-item v-if="reviewAction === 'REJECT'" label="驳回原因(必填)" required>
        <a-textarea v-model:value="reviewReason" :rows="3" />
      </a-form-item>
    </a-modal>

    <!-- 附件查看(M 类) -->
    <a-modal v-model:open="attachmentOpen" title="申请附件" :footer="null" width="560px">
      <a-list size="small" bordered :data-source="attachments">
        <template #renderItem="{ item }">
          <a-list-item>
            {{ item.fileName }}
            <template #actions>
              <a :href="attachmentDownloadUrl(item.fileId)" target="_blank">下载</a>
            </template>
          </a-list-item>
        </template>
      </a-list>
    </a-modal>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { message } from 'ant-design-vue'
import {
  listAllApplications,
  reviewApplication,
  listAttachments,
  attachmentDownloadUrl,
} from '../../api/application'
import { translatePayload } from '../../utils/applicationPayload'

const TYPE_LABELS = { X: '新开课', T: '调停课', Y: '场地预约', C: '场地撤销', R: '成绩返回', M: '信息修改' }
const STATUS_LABELS = { PENDING: '待审核', APPROVED: '已通过', REJECTED: '已驳回', WITHDRAWN: '已撤回' }
const STATUS_COLORS = { PENDING: 'orange', APPROVED: 'green', REJECTED: 'red', WITHDRAWN: 'default' }

const typeOptions = [
  { value: 'X', label: '新开课申请' },
  { value: 'T', label: '调停课申请' },
  { value: 'Y', label: '场地预约' },
  { value: 'C', label: '场地撤销' },
  { value: 'R', label: '成绩提交返回' },
  { value: 'M', label: '个人信息修改' },
]
const statusOptions = ['PENDING', 'APPROVED', 'REJECTED', 'WITHDRAWN'].map((v) => ({ value: v, label: statusLabel(v) }))

function typeLabel(t) { return TYPE_LABELS[t] || t }
function statusLabel(s) { return STATUS_LABELS[s] || s }
function statusColor(s) { return STATUS_COLORS[s] || 'default' }
function formatTime(v) { return v ? String(v).replace('T', ' ').slice(0, 19) : '-' }
// 申请内容中文转述(E-16 走查拍板),未知结构回退 JSON
function prettyPayload(payload) {
  return translatePayload(payload)
}

const columns = [
  { title: '申请号', dataIndex: 'appId', key: 'appId', width: 160 },
  { title: '申请人', dataIndex: 'applicantId', key: 'applicantId', width: 110 },
  { title: '类型', key: 'type', width: 100 },
  { title: '状态', key: 'status', width: 100 },
  { title: '驳回原因', dataIndex: 'rejectReason', key: 'rejectReason', ellipsis: true },
  { title: '提交时间', key: 'createdAt', width: 170 },
  { title: '操作', key: 'action', width: 260 },
]

const query = reactive({ status: null, type: null, page: 1, size: 10 })
const data = ref({ items: [], total: 0, page: 1, size: 10 })
const loading = ref(false)

const pagination = computed(() => ({
  current: data.value.page,
  pageSize: data.value.size,
  total: data.value.total,
  showSizeChanger: false,
}))

async function loadAll() {
  loading.value = true
  try {
    const params = { page: query.page, size: query.size }
    if (query.status) params.status = query.status
    if (query.type) params.type = query.type
    data.value = await listAllApplications(params)
  } finally {
    loading.value = false
  }
}

function onTableChange(pagination) {
  query.page = pagination.current
  loadAll()
}

const detailOpen = ref(false)
const detailRecord = ref(null)
function showDetail(record) {
  detailRecord.value = record
  detailOpen.value = true
}

const reviewOpen = ref(false)
const reviewAction = ref('APPROVE')
const reviewRecord = ref(null)
const reviewReason = ref('')
const reviewing = ref(false)

function openReview(record, action) {
  reviewRecord.value = record
  reviewAction.value = action
  reviewReason.value = ''
  reviewOpen.value = true
}

async function confirmReview() {
  if (reviewAction.value === 'REJECT' && !reviewReason.value) {
    message.warning('驳回原因必填')
    return
  }
  reviewing.value = true
  try {
    await reviewApplication(reviewRecord.value.appId, reviewAction.value, reviewReason.value || null)
    message.success(reviewAction.value === 'APPROVE' ? '已通过,副作用已执行' : '已驳回')
    reviewOpen.value = false
    await loadAll()
  } catch (e) {
    // 统一拦截器已提示(7005 副作用失败等)
  } finally {
    reviewing.value = false
  }
}

const attachmentOpen = ref(false)
const attachments = ref([])

async function viewAttachments(record) {
  attachmentOpen.value = true
  try {
    attachments.value = (await listAttachments(record.appId)) || []
  } catch { attachments.value = [] }
}

onMounted(loadAll)
</script>

<style scoped>
.payload-pre {
  margin: 0;
  max-height: 260px;
  overflow: auto;
  font-size: 12px;
  white-space: pre-wrap;
  word-break: break-all;
}
</style>
