<template>
  <a-card :bordered="false">
    <div class="sticky-block" ref="stickyBlock">
      <a-form layout="inline" class="query-form">
      <a-form-item label="学期">
        <a-select
          v-model:value="form.semester"
          :options="semesterOptions()"
          style="width: 150px"
        />
      </a-form-item>
      <a-form-item label="星期">
        <a-select v-model:value="form.dayOfWeek" :options="dayOptions" style="width: 100px" />
      </a-form-item>
      <a-form-item label="节次">
        <a-select v-model:value="form.sectionStart" :options="startOptions" style="width: 92px" />
        <span class="range-sep">-</span>
        <a-select v-model:value="form.sectionEnd" :options="endOptions" style="width: 92px" />
      </a-form-item>
      <a-form-item label="周次">
        <a-input v-model:value="form.weeks" placeholder="如 1-16 或 3,5,7" style="width: 150px" />
      </a-form-item>
      <a-form-item label="校区">
        <a-select
          v-model:value="form.campus"
          :options="campusOptions"
          placeholder="全部"
          allow-clear
          style="width: 100px"
        />
      </a-form-item>
      <a-form-item label="楼栋">
        <a-select
          v-model:value="form.buildingCode"
          :options="buildingOptions"
          placeholder="全部"
          allow-clear
          show-search
          option-filter-prop="label"
          style="width: 100px"
        />
      </a-form-item>
      <a-form-item label="类型">
        <a-select
          v-model:value="form.venueType"
          :options="typeOptions"
          placeholder="全部"
          allow-clear
          style="width: 100px"
        />
      </a-form-item>
      <a-form-item label="容量≥">
        <a-input-number v-model:value="form.minCapacity" :min="1" style="width: 100px" />
      </a-form-item>
      <a-form-item>
        <a-button type="primary" :loading="loading" @click="search">查询空教室</a-button>
        <a-button style="margin-left: 8px" @click="resetForm">重置</a-button>
      </a-form-item>
      </a-form>

      <a-alert
        class="tip"
        type="info"
        show-icon
        message="选齐学期/星期/节次/周次后自动查询全部空教室;校区/楼栋/类型/容量每选一项在结果上即时收窄。查询逻辑:全部可用场地减去该学期该星期该节次且周次相交的已排课占用,与排课校验口径一致(仅返回可用状态场地)。"
      />
    </div>

    <a-table
      row-key="venueId"
      :columns="columns"
      :data-source="rows"
      :loading="loading"
      :pagination="pagination"
      :scroll="{ x: 700 }"
      :sticky="{ offsetHeader: stickyOffset }"
      @change="handleTableChange"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'campus'">
          {{ CAMPUS_LABEL[record.campus] || record.campus }}
        </template>
        <template v-else-if="column.key === 'venueType'">
          <a-tag :color="record.venueType === 'TEACH' ? 'blue' : 'green'">
            {{ VENUE_TYPE_LABEL[record.venueType] || record.venueType }}
          </a-tag>
        </template>
        <template v-else-if="column.key === 'action'">
          <a-button type="link" size="small" @click="goBook(record)">预约此教室</a-button>
        </template>
      </template>
    </a-table>
  </a-card>
</template>

<script setup>
import { reactive, ref, computed, watch, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { availableVenues } from '../../api/schedule'
import { getSemesterConfig } from '../../api/semesterConfig'
import { semesterOptions } from '../../utils/semester'
import { useUserStore } from '../../stores/user'

const CAMPUS_LABEL = { G: '鼓山', B: '旗山北', N: '旗山南' }
const VENUE_TYPE_LABEL = { TEACH: '教室', LAB: '实验室' }
// 楼栋属性表(campus/venueType):联动过滤与反向回填的唯一依据,与 venue 主数据一致
const BUILDINGS = [
  { code: 'GJ01', campus: 'G', venueType: 'TEACH' },
  { code: 'GS01', campus: 'G', venueType: 'LAB' },
  { code: 'BJ01', campus: 'B', venueType: 'TEACH' },
  { code: 'BJ02', campus: 'B', venueType: 'TEACH' },
  { code: 'BJ03', campus: 'B', venueType: 'TEACH' },
  { code: 'BJ04', campus: 'B', venueType: 'TEACH' },
  { code: 'BJ05', campus: 'B', venueType: 'TEACH' },
  { code: 'BS01', campus: 'B', venueType: 'LAB' },
  { code: 'BS02', campus: 'B', venueType: 'LAB' },
  { code: 'BS03', campus: 'B', venueType: 'LAB' },
  { code: 'NJ01', campus: 'N', venueType: 'TEACH' },
  { code: 'NJ02', campus: 'N', venueType: 'TEACH' },
  { code: 'NJ03', campus: 'N', venueType: 'TEACH' },
  { code: 'NJ04', campus: 'N', venueType: 'TEACH' },
  { code: 'NS01', campus: 'N', venueType: 'LAB' },
  { code: 'NS02', campus: 'N', venueType: 'LAB' },
]

// 星期显示统一为一二三四五六日(拍板 2026-12-12),value 仍为 1~7
const dayOptions = [
  { value: 1, label: '一' },
  { value: 2, label: '二' },
  { value: 3, label: '三' },
  { value: 4, label: '四' },
  { value: 5, label: '五' },
  { value: 6, label: '六' },
  { value: 7, label: '日' },
]
const sectionOptions = Array.from({ length: 10 }, (_, i) => ({ value: i + 1, label: `第 ${i + 1} 节` }))
const campusOptions = Object.entries(CAMPUS_LABEL).map(([value, label]) => ({ value, label }))
// 楼栋下拉按已选校区/类型联动过滤:选实验室只出实验楼,选鼓山只出鼓山楼栋(拍板 2026-12-12)
const buildingOptions = computed(() =>
  BUILDINGS
    .filter((b) => (!form.campus || b.campus === form.campus)
      && (!form.venueType || b.venueType === form.venueType))
    .map((b) => ({ value: b.code, label: b.code })),
)
const typeOptions = [
  { value: 'TEACH', label: '教室' },
  { value: 'LAB', label: '实验室' },
]

const loading = ref(false)

// 表头吸顶位置动态跟随固定块实际高度(提示框换行数随窗口宽度变化,固定偏移会露出数据行)
const stickyBlock = ref<HTMLElement | null>(null)
const stickyOffset = ref(228)
onMounted(() => {
  const el = stickyBlock.value
  if (!el) return
  const update = () => {
    stickyOffset.value = 64 + Math.round(el.getBoundingClientRect().height)
  }
  update()
  new ResizeObserver(update).observe(el)
})
const rows = ref([])
const router = useRouter()
const userStore = useUserStore()
const form = reactive({
  semester: undefined,
  dayOfWeek: undefined,
  sectionStart: undefined,
  sectionEnd: undefined,
  weeks: '',
  campus: undefined,
  buildingCode: undefined,
  venueType: undefined,
  minCapacity: undefined,
})

// 节次选项联动(拍板 2026-12-12):前一节不大于后一节,允许相等(单节查询)
const startOptions = computed(() =>
  sectionOptions.filter((o) => !form.sectionEnd || o.value <= form.sectionEnd))
const endOptions = computed(() =>
  sectionOptions.filter((o) => !form.sectionStart || o.value >= form.sectionStart))
watch(() => form.sectionStart, (v) => {
  if (v && form.sectionEnd && form.sectionEnd < v) form.sectionEnd = v
})
watch(() => form.sectionEnd, (v) => {
  if (v && form.sectionStart && form.sectionStart > v) form.sectionStart = v
})

// 选楼栋后,校区未选则回填;类型强制同步为该楼类型(拍板 2026-12-12:楼栋已选⇒类型=该楼类型)
// 注意:watch 引用 form,必须声明在 form 之后(Vue watch 注册时会立即执行一次 getter 取旧值)
watch(() => form.buildingCode, (code) => {
  if (!code) return
  const b = BUILDINGS.find((x) => x.code === code)
  if (!b) return
  if (!form.campus) form.campus = b.campus
  form.venueType = b.venueType
})
// 类型被手动清空且楼栋已选时,按楼栋类型回填;改成与楼栋矛盾的类型则由下方 watch 清空楼栋
watch(() => form.venueType, (t) => {
  if (t || !form.buildingCode) return
  const b = BUILDINGS.find((x) => x.code === form.buildingCode)
  if (b) form.venueType = b.venueType
})
// 已选楼栋与新选的校区/类型矛盾时清空楼栋,杜绝矛盾组合静默空结果
watch(() => [form.campus, form.venueType], () => {
  if (!form.buildingCode) return
  const b = BUILDINGS.find((x) => x.code === form.buildingCode)
  if (b && ((form.campus && b.campus !== form.campus)
    || (form.venueType && b.venueType !== form.venueType))) {
    form.buildingCode = undefined
  }
})
const pagination = reactive({
  current: 1,
  pageSize: 10,
  total: 0,
  showSizeChanger: true,
  showTotal: (total) => `共 ${total} 间`,
})

// 操作列仅教师/学生显示:管理员无申请入口(Y 类由教师/学生发起,拍板 2026-12-12),对 ADMIN 隐藏
const columns = computed(() => {
  const base = [
    { title: '编号', dataIndex: 'venueId', width: 110 },
    { title: '名称', dataIndex: 'venueName', width: 150 },
    { title: '校区', key: 'campus', width: 90 },
    { title: '楼栋', dataIndex: 'buildingCode', width: 90 },
    { title: '类型', key: 'venueType', width: 90 },
    { title: '容量', dataIndex: 'capacity', width: 90 },
  ]
  if (userStore.user?.role !== 'ADMIN') base.push({ title: '操作', key: 'action', width: 110 })
  return base
})

const allPages = ref([])

// 时间类条件(学期/星期/节次/周次)决定占用扣除,须后端查询;筛选类(校区/楼栋/类型/容量)为场地属性,前端本地收窄
function timeReady() {
  return form.semester && form.dayOfWeek && form.sectionStart && form.sectionEnd
    && form.sectionEnd >= form.sectionStart && form.weeks.trim()
}

let fetchTimer = null
async function fetchVenues() {
  loading.value = true
  try {
    const params = {
      semester: form.semester,
      dayOfWeek: form.dayOfWeek,
      sectionStart: form.sectionStart,
      sectionEnd: form.sectionEnd,
      weeks: form.weeks.trim(),
    }
    const data = await availableVenues(params)
    allPages.value = data || []
    pagination.current = 1
  } catch {
    // 错误提示由 axios 拦截器统一处理(4010 周次非法/4012 学期配置缺失/9000 参数非法)
    allPages.value = []
  } finally {
    loading.value = false
    applyPage()
  }
}

// 热更新(拍板 2026-12-12):时间类条件选齐即自动查询显示全部空教室,300ms 防抖覆盖周次手输;未选齐清空结果
watch(() => [form.semester, form.dayOfWeek, form.sectionStart, form.sectionEnd, form.weeks], () => {
  if (fetchTimer) clearTimeout(fetchTimer)
  if (!timeReady()) {
    allPages.value = []
    pagination.current = 1
    applyPage()
    return
  }
  fetchTimer = setTimeout(fetchVenues, 300)
})

// 每选择一个筛选选项,在已拉取结果上按范围本地收窄,即时生效不打后端
watch(() => [form.campus, form.buildingCode, form.venueType, form.minCapacity], () => {
  pagination.current = 1
  applyPage()
})

async function search() {
  if (!timeReady()) return
  if (fetchTimer) clearTimeout(fetchTimer)
  await fetchVenues()
}

function applyPage() {
  const filtered = allPages.value.filter((r) =>
    (!form.campus || r.campus === form.campus)
    && (!form.buildingCode || r.buildingCode === form.buildingCode)
    && (!form.venueType || r.venueType === form.venueType)
    && (!form.minCapacity || r.capacity >= form.minCapacity))
  const start = (pagination.current - 1) * pagination.pageSize
  rows.value = filtered.slice(start, start + pagination.pageSize)
  pagination.total = filtered.length
}

function resetForm() {
  form.semester = undefined
  form.dayOfWeek = undefined
  form.sectionStart = undefined
  form.sectionEnd = undefined
  form.weeks = ''
  form.campus = undefined
  form.buildingCode = undefined
  form.venueType = undefined
  form.minCapacity = undefined
  rows.value = []
  pagination.total = 0
}

function handleTableChange(page) {
  pagination.current = page.current
  pagination.pageSize = page.pageSize
  applyPage()
}

// 一键跳转场地预约(走查补齐 2026-12-15):预填场地/日期/节次到申请中心 Y 类表单。
// 日期换算:学期配置 startDate 视为第 1 周周一,日期 = startDate + (周次-1)×7 + (星期-1);
// 周次多段(如 3,5,7)取第一个;取不到学期配置(4012)时降级仅预填场地与节次;
// 使用事由留空由用户填写(拍板),提交时仍走后端占用冲突校验兜底。
async function goBook(record) {
  const query = {
    preset: 'Y',
    venueId: record.venueId,
    startPeriod: form.sectionStart,
    endPeriod: form.sectionEnd,
  }
  const firstWeek = String(form.weeks).trim().split(/[^0-9]+/).filter(Boolean).map(Number)[0]
  if (firstWeek) {
    try {
      const cfg = await getSemesterConfig(form.semester)
      if (cfg && cfg.startDate) {
        const d = new Date(cfg.startDate)
        d.setDate(d.getDate() + (firstWeek - 1) * 7 + (form.dayOfWeek - 1))
        const pad = (n) => String(n).padStart(2, '0')
        query.bookDate = `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
      }
    } catch { /* 学期配置缺失降级:仅预填场地与节次 */ }
  }
  router.push({ path: '/applications', query })
}
</script>

<style scoped>
.query-form {
  row-gap: 8px;
}

/* E-16 走查拍板:筛选区+提示框整块固定(页面标题已在 MainLayout header 内固定;本页无卡片头) */
.sticky-block {
  position: sticky;
  top: 64px;
  z-index: 30;
  background: #fff;
  padding-bottom: 16px;
}
.range-sep {
  margin: 0 4px;
}

.tip {
  margin: 12px 0 0;
}
</style>
