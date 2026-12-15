<template>
  <div>
    <a-tabs v-model:activeKey="activeTab">
      <a-tab-pane key="submit" tab="提交申请">
        <a-card>
          <a-form layout="vertical" style="max-width: 640px">
            <a-form-item label="申请类型" required>
              <a-select v-model:value="form.type" :options="typeOptions" @change="onTypeChange" />
            </a-form-item>

            <!-- X 新开课 -->
            <template v-if="form.type === 'X'">
              <a-form-item label="课程名称" required><a-input v-model:value="x.courseName" /></a-form-item>
              <a-form-item label="课程性质" required>
                <a-select v-model:value="x.natureCode" :options="natureOptions" />
              </a-form-item>
              <a-form-item label="学时" required><a-input-number v-model:value="x.hours" :min="1" style="width: 100%" /></a-form-item>
              <a-form-item label="学分" required><a-input-number v-model:value="x.credits" :min="0.5" :max="10" :step="0.5" style="width: 100%" /></a-form-item>
              <a-form-item label="容量" required><a-input-number v-model:value="x.capacity" :min="1" style="width: 100%" /></a-form-item>
              <a-form-item label="面向专业号" required><a-input v-model:value="x.majorNo" placeholder="如 0101" /></a-form-item>
              <a-form-item label="开课学期" required><a-input v-model:value="x.semester" placeholder="如 2026-1" /></a-form-item>
            </template>

            <!-- T 调停课 -->
            <template v-if="form.type === 'T'">
              <a-form-item label="教学班ID" required><a-input-number v-model:value="t.teachingClassId" style="width: 100%" /></a-form-item>
              <a-form-item label="原排课ID" required><a-input-number v-model:value="t.scheduleId" style="width: 100%" /></a-form-item>
              <a-row :gutter="12">
                <a-col :span="8">
                  <a-form-item label="原课星期" required>
                    <a-select v-model:value="t.originalWeekday" :options="weekdayOptions" />
                  </a-form-item>
                </a-col>
                <a-col :span="8">
                  <a-form-item label="原课起始节次" required>
                    <a-select v-model:value="t.originalStart" :options="periodOptions" />
                  </a-form-item>
                </a-col>
                <a-col :span="8">
                  <a-form-item label="原课周次" required>
                    <a-select v-model:value="t.originalWeeks" :options="weekOptions" />
                  </a-form-item>
                </a-col>
              </a-row>
              <a-form-item>
                <a-checkbox v-model:checked="t.pureStop">纯停课(不安排现课)</a-checkbox>
              </a-form-item>
              <template v-if="!t.pureStop">
                <a-row :gutter="12">
                  <a-col :span="6">
                    <a-form-item label="现课星期" required>
                      <a-select v-model:value="t.replacementWeekday" :options="weekdayOptions" />
                    </a-form-item>
                  </a-col>
                  <a-col :span="6">
                    <a-form-item label="起始节次" required>
                      <a-select v-model:value="t.replacementStart" :options="repStartOptions" />
                    </a-form-item>
                  </a-col>
                  <a-col :span="6">
                    <a-form-item label="结束节次" required>
                      <a-select v-model:value="t.replacementEnd" :options="repEndOptions" />
                    </a-form-item>
                  </a-col>
                  <a-col :span="6">
                    <a-form-item label="周次" required>
                      <a-select v-model:value="t.weekNo" :options="weekOptions" />
                    </a-form-item>
                  </a-col>
                </a-row>
                <a-form-item label="现课场地" required><a-input v-model:value="t.venueId" placeholder="如 GJ01-302" /></a-form-item>
              </template>
              <a-form-item label="理由" required><a-textarea v-model:value="t.reason" :rows="2" /></a-form-item>
            </template>

            <!-- Y 场地预约 -->
            <template v-if="form.type === 'Y'">
              <a-form-item label="场地编号" required><a-input v-model:value="y.venueId" placeholder="如 GJ01-302" /></a-form-item>
              <a-form-item label="使用日期" required><a-input v-model:value="y.bookDate" placeholder="yyyy-MM-dd" /></a-form-item>
              <a-row :gutter="12">
                <a-col :span="8">
                  <a-form-item label="起始节次" required><a-select v-model:value="y.startPeriod" :options="yStartOptions" /></a-form-item>
                </a-col>
                <a-col :span="8">
                  <a-form-item label="结束节次" required><a-select v-model:value="y.endPeriod" :options="yEndOptions" /></a-form-item>
                </a-col>
              </a-row>
              <a-form-item label="用途说明" required><a-textarea v-model:value="y.reason" :rows="2" /></a-form-item>
            </template>

            <!-- C 场地撤销:占用记录下拉选择(走查补齐,替代手填 bookingId);接口不可用时回退手输 -->
            <template v-if="form.type === 'C'">
              <a-form-item label="选择占用记录" required>
                <a-select
                  v-model:value="c.bookingId"
                  :options="bookingOptions"
                  :loading="bookingsLoading"
                  show-search
                  option-filter-prop="label"
                  placeholder="选择要撤销的场地占用"
                  style="width: 100%"
                />
              </a-form-item>
              <a-alert
                v-if="bookingOptions.length === 0 && !bookingsLoading"
                type="info"
                show-icon
                message="暂无占用中的场地记录:仅本人场地预约申请审核通过后才会产生占用,已撤销的占用不再显示。"
              />
              <a-form-item v-if="bookingsLoadFailed" label="占用记录ID(查询接口不可用时手输)" required>
                <a-input-number v-model:value="c.bookingId" style="width: 100%" />
              </a-form-item>
            </template>

            <!-- R 成绩返回 -->
            <template v-if="form.type === 'R'">
              <a-form-item label="教学班ID" required><a-input-number v-model:value="r.teachingClassId" style="width: 100%" /></a-form-item>
              <a-form-item label="理由(不少于 5 字)" required><a-textarea v-model:value="r.reason" :rows="2" /></a-form-item>
            </template>

            <!-- M 个人信息修改 -->
            <template v-if="form.type === 'M'">
              <a-form-item label="变更字段" required>
                <a-select v-model:value="m.field" :options="profileFieldOptions" />
              </a-form-item>
              <a-form-item label="变更后取值" required><a-input v-model:value="m.newValue" /></a-form-item>
              <a-form-item label="理由" required><a-textarea v-model:value="m.reason" :rows="2" /></a-form-item>
              <a-alert type="info" show-icon :message="profileFieldHint" />
            </template>

            <a-button type="primary" :loading="submitting" @click="onSubmit">提交申请</a-button>
          </a-form>
        </a-card>
      </a-tab-pane>

      <a-tab-pane key="mine" tab="我的申请">
        <a-card>
          <a-space style="margin-bottom: 12px" wrap>
            <a-select v-model:value="query.status" :options="statusOptions" placeholder="状态" style="width: 140px" allowClear @change="loadMine" />
            <a-select v-model:value="query.type" :options="typeOptions" placeholder="类型" style="width: 140px" allowClear @change="loadMine" />
            <a-button @click="loadMine">刷新</a-button>
          </a-space>
          <a-table
            :columns="mineColumns"
            :data-source="mine.items"
            :loading="loadingMine"
            row-key="appId"
            :pagination="minePagination"
            @change="onMineTableChange"
            :sticky="{ offsetHeader: 64 }"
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
                  <a-popconfirm v-if="record.status === 'PENDING'" title="确认撤回该申请?" @confirm="onWithdraw(record)">
                    <a-button size="small" danger>撤回</a-button>
                  </a-popconfirm>
                  <a-button v-if="record.type === 'M' && record.status === 'PENDING'" size="small" @click="openAttachments(record)">
                    附件({{ record._attachmentCount ?? 0 }})
                  </a-button>
                </a-space>
              </template>
            </template>
          </a-table>
        </a-card>
      </a-tab-pane>
    </a-tabs>

    <!-- 申请明细 -->
    <a-modal v-model:open="detailOpen" title="申请明细" :footer="null" width="640px">
      <a-descriptions v-if="detailRecord" :column="1" size="small" bordered>
        <a-descriptions-item label="申请号">{{ detailRecord.appId }}</a-descriptions-item>
        <a-descriptions-item label="类型">{{ typeLabel(detailRecord.type) }}</a-descriptions-item>
        <a-descriptions-item label="状态">{{ statusLabel(detailRecord.status) }}</a-descriptions-item>
        <a-descriptions-item v-if="detailRecord.rejectReason" label="驳回原因">{{ detailRecord.rejectReason }}</a-descriptions-item>
        <a-descriptions-item v-if="detailRecord.reviewerId" label="审核人">{{ detailRecord.reviewerId }}({{ formatTime(detailRecord.reviewTime) }})</a-descriptions-item>
        <a-descriptions-item label="申请内容">
          <pre class="payload-pre">{{ prettyPayload(detailRecord.payload) }}</pre>
        </a-descriptions-item>
      </a-descriptions>
    </a-modal>

    <!-- M 类附件 -->
    <a-modal v-model:open="attachmentOpen" title="附件管理" :footer="null" width="560px">
      <a-upload
        :show-upload-list="false"
        :custom-request="onUpload"
        accept=".pdf,.jpg,.png,.docx"
      >
        <a-button type="primary" size="small">上传附件(pdf/jpg/png/docx,≤10MB)</a-button>
      </a-upload>
      <a-list style="margin-top: 12px" size="small" bordered :data-source="attachments">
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
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { message } from 'ant-design-vue'
import {
  submitApplication,
  listMyApplications,
  listMyBookings,
  withdrawApplication,
  uploadAttachment,
  listAttachments,
  attachmentDownloadUrl,
} from '../../api/application'
import { useUserStore } from '../../stores/user'

const userStore = useUserStore()
// 2026-12-12 管理员拍板:学生可发起 Y 场地预约/C 场地撤销/M 个人信息修改(仅联系方式),教师全部六类
const isStudent = computed(() => userStore.user?.role === 'STUDENT')

const typeOptions = computed(() => isStudent.value
  ? [
      { value: 'Y', label: '场地预约' },
      { value: 'C', label: '场地撤销' },
      { value: 'M', label: '个人信息修改' },
    ]
  : [
      { value: 'X', label: '新开课申请' },
      { value: 'T', label: '调停课申请' },
      { value: 'Y', label: '场地预约' },
      { value: 'C', label: '场地撤销' },
      { value: 'R', label: '成绩提交返回' },
      { value: 'M', label: '个人信息修改' },
    ])
const natureOptions = ['必修', '限选', '任选', '实验', '公共基础'].map((v) => ({ value: v, label: v }))
const profileFieldOptions = computed(() => isStudent.value
  ? [
      { value: 'phone', label: '联系电话' },
      { value: 'email', label: '电子邮箱' },
    ]
  : [
      { value: 'phone', label: '联系电话' },
      { value: 'email', label: '电子邮箱' },
      { value: 'title', label: '职称' },
      { value: 'qualification', label: '任教资格' },
    ])
const profileFieldHint = computed(() => isStudent.value
  ? '学生仅联系方式(联系电话/电子邮箱)可经申请变更;如需附证明材料,提交后可在【我的申请】中上传附件(pdf/jpg/png/docx,≤10MB)。'
  : '仅联系方式/职称/任教资格可经申请变更;如需附证明材料,提交后可在【我的申请】中上传附件(pdf/jpg/png/docx,≤10MB)。')
const TYPE_LABELS = { X: '新开课', T: '调停课', Y: '场地预约', C: '场地撤销', R: '成绩返回', M: '信息修改' }
const STATUS_LABELS = { PENDING: '待审核', APPROVED: '已通过', REJECTED: '已驳回', WITHDRAWN: '已撤回' }
const STATUS_COLORS = { PENDING: 'orange', APPROVED: 'green', REJECTED: 'red', WITHDRAWN: 'default' }
// 注意:statusOptions 的 map 会立即调用 statusLabel,必须声明在 STATUS_LABELS 之后(TDZ)
const statusOptions = ['PENDING', 'APPROVED', 'REJECTED', 'WITHDRAWN'].map((v) => ({ value: v, label: statusLabel(v) }))
// 星期表示统一为一二三四五六日(拍板 2026-12-12),value 仍为 1~7(1=一)
const WEEKDAY_CN = ['一', '二', '三', '四', '五', '六', '日']
const weekdayOptions = WEEKDAY_CN.map((c, i) => ({ value: i + 1, label: c }))
const periodOptions = Array.from({ length: 10 }, (_, i) => ({ value: i + 1, label: `第${i + 1}节` }))
// 周次改具体周选择(拍板 2026-12-12):第一周~第十六周,提交时传单值周次表达式(如 "3")
const WEEK_CN = ['一', '二', '三', '四', '五', '六', '七', '八', '九', '十', '十一', '十二', '十三', '十四', '十五', '十六']
const weekOptions = WEEK_CN.map((c, i) => ({ value: i + 1, label: `第${c}周` }))

function typeLabel(t) { return TYPE_LABELS[t] || t }
function statusLabel(s) { return STATUS_LABELS[s] || s }
function statusColor(s) { return STATUS_COLORS[s] || 'default' }
function formatTime(v) { return v ? String(v).replace('T', ' ').slice(0, 19) : '-' }
function prettyPayload(payload) {
  try { return JSON.stringify(JSON.parse(payload), null, 2) } catch { return payload }
}

const activeTab = ref('submit')
const submitting = ref(false)

const form = reactive({ type: 'M' })
const x = reactive({ courseName: '', natureCode: '必修', hours: 32, credits: 2, capacity: 50, majorNo: '', semester: '' })
const t = reactive({ teachingClassId: null, scheduleId: null, originalWeekday: 1, originalStart: 1, originalWeeks: 1, pureStop: false, replacementWeekday: 3, replacementStart: 3, replacementEnd: 4, weekNo: 1, venueId: '', reason: '' })
const y = reactive({ venueId: '', bookDate: '', startPeriod: 1, endPeriod: 2, reason: '' })
const c = reactive({ bookingId: null })
const r = reactive({ teachingClassId: null, reason: '' })
const m = reactive({ field: 'phone', newValue: '', reason: '' })

// 调课现课节次约束(拍板 2026-12-12):起始不得大于结束,允许相等(单节);
// 两端选项互过滤 + watch 自动纠正兜底。注意:watch 必须声明在 reactive 之后(Vue watch 注册时
// 立即执行 getter,声明在前依赖追踪静默失效——FreeVenueView 同款踩坑)
const repStartOptions = computed(() =>
  periodOptions.filter((o) => !t.replacementEnd || o.value <= t.replacementEnd))
const repEndOptions = computed(() =>
  periodOptions.filter((o) => !t.replacementStart || o.value >= t.replacementStart))
watch(() => t.replacementStart, (v) => {
  if (v && t.replacementEnd && t.replacementEnd < v) t.replacementEnd = v
})
watch(() => t.replacementEnd, (v) => {
  if (v && t.replacementStart && t.replacementStart > v) t.replacementStart = v
})

// 场地预约节次同样适用(起始≤结束,允许相等)
const yStartOptions = computed(() =>
  periodOptions.filter((o) => !y.endPeriod || o.value <= y.endPeriod))
const yEndOptions = computed(() =>
  periodOptions.filter((o) => !y.startPeriod || o.value >= y.startPeriod))
watch(() => y.startPeriod, (v) => {
  if (v && y.endPeriod && y.endPeriod < v) y.endPeriod = v
})
watch(() => y.endPeriod, (v) => {
  if (v && y.startPeriod && y.startPeriod > v) y.startPeriod = v
})

// C 类撤销占用下拉(走查补齐):切换到"场地撤销"时加载本人 ACTIVE 占用,替代手填 bookingId
const bookingsLoading = ref(false)
const bookingsLoadFailed = ref(false)
const bookings = ref([])
const bookingOptions = computed(() => bookings.value.map((b) => ({
  value: Number(b.bookingId),
  label: `#${b.bookingId} · ${b.venueId} · ${b.bookDate} · 第${b.startPeriod}-${b.endPeriod}节 · 申请${b.appId}`,
})))
async function loadMyBookings() {
  bookingsLoading.value = true
  bookingsLoadFailed.value = false
  try {
    bookings.value = await listMyBookings()
  } catch (e) {
    bookings.value = []
    bookingsLoadFailed.value = true
  } finally {
    bookingsLoading.value = false
  }
}
watch(() => form.type, (v) => {
  if (v === 'C') loadMyBookings()
})

function onTypeChange() { /* 切换类型保留各自表单状态 */ }

function buildPayload() {
  switch (form.type) {
    case 'X':
      return { courseName: x.courseName, natureCode: x.natureCode, hours: x.hours, credits: x.credits, capacity: x.capacity, majors: [x.majorNo], semester: x.semester }
    case 'T': {
      const payload = { teachingClassId: t.teachingClassId, original: { scheduleId: t.scheduleId, weekday: t.originalWeekday, startPeriod: t.originalStart, weeks: String(t.originalWeeks) } }
      payload.replacement = t.pureStop ? null : { weekday: t.replacementWeekday, startPeriod: t.replacementStart, endPeriod: t.replacementEnd, weeks: String(t.weekNo), venueId: t.venueId }
      payload.reason = t.reason
      return payload
    }
    case 'Y':
      return { venueId: y.venueId, bookDate: y.bookDate, startPeriod: y.startPeriod, endPeriod: y.endPeriod, reason: y.reason }
    case 'C':
      return { bookingId: c.bookingId }
    case 'R':
      return { teachingClassId: r.teachingClassId, reason: r.reason }
    case 'M':
      return { fields: [{ field: m.field, newValue: m.newValue }], reason: m.reason }
    default:
      return {}
  }
}

async function onSubmit() {
  submitting.value = true
  try {
    const created = await submitApplication(form.type, buildPayload())
    message.success(`已提交,申请号 ${created.appId}`)
    activeTab.value = 'mine'
    await loadMine()
  } catch (e) {
    // 统一拦截器已提示
  } finally {
    submitting.value = false
  }
}

const mineColumns = [
  { title: '申请号', dataIndex: 'appId', key: 'appId', width: 160 },
  { title: '类型', key: 'type', width: 100 },
  { title: '状态', key: 'status', width: 100 },
  { title: '驳回原因', dataIndex: 'rejectReason', key: 'rejectReason', ellipsis: true },
  { title: '提交时间', key: 'createdAt', width: 170 },
  { title: '操作', key: 'action', width: 220 },
]

const query = reactive({ status: null, type: null, page: 1, size: 10 })
const mine = ref({ items: [], total: 0, page: 1, size: 10 })
const loadingMine = ref(false)

const minePagination = computed(() => ({
  current: mine.value.page,
  pageSize: mine.value.size,
  total: mine.value.total,
  showSizeChanger: false,
}))

async function loadMine() {
  loadingMine.value = true
  try {
    const params = { page: query.page, size: query.size }
    if (query.status) params.status = query.status
    if (query.type) params.type = query.type
    mine.value = await listMyApplications(params)
    // M 类待审申请附上附件数,便于发现"有附件可传"
    for (const item of mine.value.items || []) {
      if (item.type === 'M' && item.status === 'PENDING') {
        try {
          const list = await listAttachments(item.appId)
          item._attachmentCount = (list || []).length
        } catch { item._attachmentCount = 0 }
      }
    }
  } finally {
    loadingMine.value = false
  }
}

function onMineTableChange(pagination) {
  query.page = pagination.current
  loadMine()
}

const detailOpen = ref(false)
const detailRecord = ref(null)
function showDetail(record) {
  detailRecord.value = record
  detailOpen.value = true
}

async function onWithdraw(record) {
  try {
    await withdrawApplication(record.appId)
    message.success('已撤回')
    await loadMine()
  } catch (e) { /* 统一提示 */ }
}

const attachmentOpen = ref(false)
const attachments = ref([])
const attachmentAppId = ref('')

async function openAttachments(record) {
  attachmentAppId.value = record.appId
  attachmentOpen.value = true
  await reloadAttachments()
}

async function reloadAttachments() {
  try {
    attachments.value = (await listAttachments(attachmentAppId.value)) || []
  } catch { attachments.value = [] }
}

async function onUpload({ file, onSuccess, onError }) {
  const formData = new FormData()
  formData.append('file', file)
  try {
    await uploadAttachment(attachmentAppId.value, formData)
    message.success('附件已上传')
    onSuccess?.()
    await reloadAttachments()
    await loadMine()
  } catch (e) {
    onError?.(e)
  }
}

onMounted(() => {
  loadMine()
  applyPresetFromQuery()
})

// 空教室查询一键跳转预填(走查补齐 2026-12-15):
// /applications?preset=Y&venueId=&bookDate=&startPeriod=&endPeriod= → 自动切到"提交申请"
// 并选中 Y 场地预约,预填场地/日期/节次;使用事由留空由用户填写(拍板),不自动提交。
const route = useRoute()
function applyPresetFromQuery() {
  if (route.query.preset !== 'Y') return
  activeTab.value = 'submit'
  form.type = 'Y'
  y.venueId = String(route.query.venueId || '')
  if (route.query.bookDate) y.bookDate = String(route.query.bookDate)
  const sp = Number(route.query.startPeriod)
  const ep = Number(route.query.endPeriod)
  if (sp >= 1 && sp <= 10) y.startPeriod = sp
  if (ep >= 1 && ep <= 10) y.endPeriod = ep
  message.info('已预填空教室查询带入的场地/日期/节次,请补充使用事由后提交')
}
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
