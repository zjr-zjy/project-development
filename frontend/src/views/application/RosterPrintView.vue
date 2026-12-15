<template>
  <div class="roster-print">
    <div class="print-toolbar no-print">
      <span class="count-label">点名次数：</span>
      <a-select v-model:value="rollCount" :options="countOptions" style="width: 96px" />
      <a-button type="primary" @click="print">打印</a-button>
      <a-button @click="back">返回</a-button>
    </div>

    <div v-if="roster" class="roster-sheet">
      <h2 class="roster-title">课 程 点 名 册</h2>
      <div class="roster-meta">
        <span>课程编号：{{ roster.courseNo }}</span>
        <span>课程名称：{{ roster.courseName }}</span>
        <span>学期：{{ roster.semester }}</span>
        <span>任课教师：{{ roster.teacherName }}</span>
        <span>班级：{{ classText }}</span>
        <span>应到：{{ sortedStudents.length }} 人</span>
        <span>打印日期：{{ printDate }}</span>
      </div>

      <!-- 2026-12-15 拍板 v2 版式:无班级列;日期行在最上(每次点名一个日期空格),
           第N次标签在日期行下一行,第一次点名从"日期"标签后第一列开始 -->
      <table class="roster-table">
        <thead>
          <tr>
            <th :colspan="3" class="date-label">日期</th>
            <th v-for="i in rollCount" :key="'date-' + i" class="date-cell"></th>
            <th rowspan="2" class="remark-col">备注</th>
          </tr>
          <tr>
            <th class="left index-col">序号</th>
            <th class="left no-col">学号</th>
            <th class="left name-col">姓名</th>
            <th v-for="i in rollCount" :key="'round-' + i" class="sign-cell">第{{ i }}次</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="(student, index) in sortedStudents" :key="student.studentNo">
            <td class="center">{{ index + 1 }}</td>
            <td>{{ student.studentNo }}</td>
            <td>{{ student.studentName }}</td>
            <td v-for="i in rollCount" :key="'cell-' + i"></td>
            <td></td>
          </tr>
        </tbody>
      </table>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { fetchRoster } from '../../api/application'

const route = useRoute()
const router = useRouter()
const roster = ref(null)
const printDate = ref('')

/** 点名次数可选(2026-12-15 拍板):1~20 次,默认 8 次 */
const rollCount = ref(8)
const countOptions = Array.from({ length: 20 }, (_, i) => ({ value: i + 1, label: `${i + 1} 次` }))

/** 名单按学号升序;班级列已删除,多个班级在表头信息区合并展示 */
const sortedStudents = computed(() =>
  [...(roster.value?.students || [])].sort((a, b) =>
    String(a.studentNo).localeCompare(String(b.studentNo)),
  ),
)
const classText = computed(() =>
  [...new Set(sortedStudents.value.map((s) => s.className))].filter(Boolean).join('、'),
)

async function load() {
  roster.value = await fetchRoster(route.params.courseId)
  printDate.value = new Date().toLocaleDateString('zh-CN', { hour12: false })
}

function print() {
  window.print()
}

function back() {
  router.back()
}

onMounted(load)
</script>

<style scoped>
.print-toolbar {
  display: flex;
  gap: 8px;
  margin-bottom: 12px;
  align-items: center;
}

.count-label {
  color: rgba(0, 0, 0, 0.65);
}

.roster-sheet {
  max-width: 900px;
  margin: 0 auto;
  background: #fff;
}

.roster-title {
  text-align: center;
  letter-spacing: 4px;
  margin: 8px 0 12px;
}

.roster-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 20px;
  color: #333;
  font-size: 13px;
  margin-bottom: 12px;
}

.roster-table {
  width: 100%;
  border-collapse: collapse;
}

.roster-table th,
.roster-table td {
  border: 1px solid #333;
  padding: 5px 8px;
  text-align: center;
  font-size: 13px;
}

.roster-table th {
  background: #f5f5f5;
  font-weight: 600;
}

.roster-table td.left,
.roster-table th.left {
  text-align: left;
}

.date-cell,
.sign-cell {
  min-width: 52px;
}

.date-cell {
  height: 30px;
}

.remark-col {
  width: 90px;
}

.index-col {
  width: 44px;
}

.no-col {
  width: 130px;
}

.name-col {
  width: 90px;
}

/* 打印样式:工具栏与系统侧边栏/顶部栏全部隐藏,仅输出点名册(2026-12-15 拍板) */
@media print {
  .no-print {
    display: none !important;
  }

  .roster-sheet {
    max-width: none;
  }

  @page {
    size: A4 portrait;
    margin: 10mm;
  }
}
</style>

<style>
/* 非 scoped:打印时隐藏主布局侧边栏与顶部栏(MainLayout 的 .sider/.header) */
@media print {
  .sider,
  .header {
    display: none !important;
  }

  .roster-table thead {
    display: table-header-group;
  }

  .roster-table tr {
    page-break-inside: avoid;
  }
}
</style>
