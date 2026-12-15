<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { listMyGrades, getMyGpa } from '../../api/grade'

/**
 * 我的成绩(E-10,FR-GRD-03/04;E-14 分项展示):仅已发布成绩,学期筛选,绩点与平均学分绩点;
 * 四分项仅分项模式录入后非空,单列总分模式/缺考/缓考下为 null。
 */
const loading = ref(false)
const items = ref([])
const allSemesters = ref([])
const semester = ref('')
// 课程筛选(2026-12-15 走查修正):原来仅有学期维度;下拉选项取自全部成绩行去重(跨学期),
// show-search 模糊搜索,清空=全部课程;学生成绩为单页小数据量,本地过滤与服务端学期过滤叠加无丢数据风险
const courseFilter = ref(undefined)
const allCourseOptions = ref([])
const summary = ref({ totalCredits: null, weightedPoint: null, averagePoint: null })
const gpa = ref({ averageGpa: null, totalCredits: null, courseCount: 0 })

const STATUS_COLORS = {
  已录入: 'green',
  缺考: 'orange',
  缓考: 'blue',
  待录入: 'default',
}

const columns = [
  { title: '学期', dataIndex: 'semester', width: 130 },
  { title: '课程编号', dataIndex: 'courseNo', width: 130 },
  { title: '课程名称', dataIndex: 'courseName' },
  { title: '学分', dataIndex: 'credits', width: 70 },
  { title: '作业', dataIndex: 'homeworkScore', width: 70 },
  { title: '平时', dataIndex: 'routineScore', width: 70 },
  { title: '实验', dataIndex: 'experimentScore', width: 70 },
  { title: '期末', dataIndex: 'finalScore', width: 70 },
  { title: '总评', dataIndex: 'score', width: 80 },
  { title: '绩点', dataIndex: 'gradePoint', width: 80 },
  { title: '状态', dataIndex: 'status', width: 80 },
]

async function load() {
  loading.value = true
  try {
    // 学期筛选走服务端过滤(/my 支持 semester 参数),避免全量超过单页上限时本地筛选丢数据
    const data = await listMyGrades({ page: 1, size: 100, semester: semester.value || undefined })
    items.value = data.items || []
    summary.value = data.summary || summary.value
    if (!semester.value) {
      allSemesters.value = [...new Set(items.value.map((item) => item.semester))].sort().reverse()
      // 课程选项在"全部学期"口径下采集缓存,学期切换不收窄可选课程
      allCourseOptions.value = [
        ...new Map(
          items.value.map((item) => [
            item.courseNo,
            { value: item.courseNo, label: `${item.courseNo} ${item.courseName}` },
          ]),
        ).values(),
      ].sort((a, b) => a.value.localeCompare(b.value))
    }
  } catch {
    // 错误提示由 axios 拦截器统一处理
  } finally {
    loading.value = false
  }
}

onMounted(async () => {
  await load()
  gpa.value = await getMyGpa().catch(() => gpa.value)
})

watch(semester, load)

const visibleItems = computed(() =>
  items.value.filter(
    (item) =>
      (!semester.value || item.semester === semester.value)
      && (!courseFilter.value || item.courseNo === courseFilter.value),
  ),
)

function format(value) {
  return value === null || value === undefined ? '-' : value
}
</script>

<template>
  <div>
    <a-row :gutter="16" style="margin-bottom: 16px">
      <a-col :span="8">
        <a-card size="small">
          <a-statistic
            title="平均学分绩点"
            :value="gpa.averageGpa ?? '-'"
            :precision="gpa.averageGpa === null ? undefined : 2"
            style="margin: 0"
          />
          <div class="stat-sub">参与绩点课程 {{ gpa.courseCount }} 门</div>
        </a-card>
      </a-col>
      <a-col :span="8">
        <a-card size="small">
          <a-statistic title="总学分(参与绩点)" :value="format(summary.totalCredits)" style="margin: 0" />
          <div class="stat-sub">课程学分绩点合计 {{ format(summary.weightedPoint) }}</div>
        </a-card>
      </a-col>
      <a-col :span="8">
        <a-card size="small">
          <a-statistic title="已发布成绩" :value="items.length" style="margin: 0" />
          <div class="stat-sub">缺考/缓考/未发布不参与绩点</div>
        </a-card>
      </a-col>
    </a-row>

    <div class="toolbar">
      <a-select
        v-model:value="semester"
        style="width: 200px"
        :options="[
          { value: '', label: '全部学期' },
          ...allSemesters.map((s) => ({ value: s, label: s })),
        ]"
        placeholder="学期筛选"
      />
      <a-select
        v-model:value="courseFilter"
        style="width: 280px"
        :options="allCourseOptions"
        show-search
        option-filter-prop="label"
        allow-clear
        placeholder="课程筛选(可搜索)"
      />
      <span class="hint">仅展示已发布成绩;缺考/缓考不参与绩点计算</span>
    </div>

    <a-table
      :columns="columns"
      :data-source="visibleItems"
      :loading="loading"
      :row-key="(record) => record.semester + '@' + record.courseNo"
      :pagination="{ pageSize: 10, showTotal: (total) => `共 ${total} 条` }"
      size="middle"
    >
      <template #emptyText>暂无已发布成绩</template>
      <template #bodyCell="{ column, record }">
        <template
          v-if="['homeworkScore', 'routineScore', 'experimentScore', 'finalScore'].includes(column.dataIndex)"
        >
          {{ format(record[column.dataIndex]) }}
        </template>
        <template v-else-if="column.dataIndex === 'score'">
          {{ record.score ?? '-' }}
        </template>
        <template v-else-if="column.dataIndex === 'gradePoint'">
          {{ record.gradePoint ?? '-' }}
        </template>
        <template v-else-if="column.dataIndex === 'status'">
          <a-tag :color="STATUS_COLORS[record.status] || 'default'">{{ record.status }}</a-tag>
        </template>
      </template>
    </a-table>
  </div>
</template>

<style scoped>
.toolbar {
  display: flex;
  gap: 12px;
  margin-bottom: 12px;
  align-items: center;
}

.hint {
  color: rgba(0, 0, 0, 0.45);
  font-size: 12px;
}

.stat-sub {
  color: rgba(0, 0, 0, 0.45);
  font-size: 12px;
  margin-top: 4px;
}
</style>
