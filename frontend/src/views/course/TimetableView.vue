<template>
  <a-card :bordered="false">
    <div class="toolbar">
      <a-tabs v-model:activeKey="activeTab" @change="loadTimetable">
        <a-tab-pane key="mine" tab="我的课表" />
        <!-- 班级课表仅管理员可见(2026-12-15 拍板):学生/教师删除该 Tab -->
        <a-tab-pane v-if="store.user?.role === 'ADMIN'" key="class" tab="班级课表" />
      </a-tabs>
    </div>

    <div class="filters">
      <a-select
        v-model:value="semester"
        :options="semesterOptions()"
        style="width: 160px"
        placeholder="学期"
      />
      <a-input
        v-if="activeTab === 'class'"
        v-model:value="className"
        placeholder="班级名称,如 软件2601"
        style="width: 200px"
        @press-enter="loadTimetable"
      />
      <a-input
        v-if="activeTab === 'mine' && store.user?.role === 'ADMIN'"
        v-model:value="adminStudentNo"
        placeholder="学号代查,如 S0101032022001"
        style="width: 200px"
        @press-enter="loadTimetable"
      />
      <a-button type="primary" :loading="loading" @click="loadTimetable">查询</a-button>
      <a-button :disabled="!timetable" @click="exportTimetable">导出</a-button>
    </div>

    <div v-if="timetable" class="timetable-head">
      <a-descriptions size="small" :column="3" :title="null">
        <a-descriptions-item label="学期">{{ timetable.semester }}</a-descriptions-item>
        <a-descriptions-item label="视角">
          {{ activeTab === 'class' ? '班级:' + timetable.ownerName : timetable.ownerName }}
        </a-descriptions-item>
        <a-descriptions-item label="条目数">{{ timetable.entries.length }}</a-descriptions-item>
      </a-descriptions>
    </div>

    <a-empty v-if="!loading && !timetable" description="请选择学期查询课表" style="margin-top: 48px" />

    <table v-if="timetable" class="week-table">
      <thead>
        <tr>
          <th class="section-col">节次</th>
          <th v-for="day in DAYS" :key="day.no" class="day-col">{{ day.label }}</th>
        </tr>
      </thead>
      <tbody>
        <tr v-for="sec in timetable.sections" :key="sec.no">
          <td class="section-cell">
            <div class="sec-no">第 {{ sec.no }} 节</div>
            <div class="sec-time">{{ sec.startTime }}-{{ sec.endTime }}</div>
          </td>
          <template v-for="day in DAYS" :key="day.no">
            <td
              v-if="!isCovered(day.no, sec.no)"
              :rowspan="cellRowspan(day.no, sec.no)"
              class="course-cell"
              :class="{ empty: cellEntries(day.no, sec.no).length === 0 }"
            >
              <div
                v-for="entry in cellEntries(day.no, sec.no)"
                :key="entry.scheduleId"
                class="course-item"
              >
                <div class="course-name">{{ entry.courseName }}</div>
                <div class="course-meta">{{ entry.teacherName }}</div>
                <div class="course-meta">{{ entry.venueName }}</div>
                <div class="course-meta">周次 {{ entry.weeks }}</div>
              </div>
            </td>
          </template>
        </tr>
      </tbody>
    </table>
  </a-card>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { classTimetable, studentTimetable, teacherTimetable } from '../../api/schedule'
import { useUserStore } from '../../stores/user'
import { currentSemester, semesterOptions } from '../../utils/semester'

// dayOfWeek 契约:1~7,1=周一;星期显示统一为一二三四五六日(拍板 2026-12-12)
const DAYS = [
  { no: 1, label: '一' },
  { no: 2, label: '二' },
  { no: 3, label: '三' },
  { no: 4, label: '四' },
  { no: 5, label: '五' },
  { no: 6, label: '六' },
  { no: 7, label: '日' },
]

const store = useUserStore()
const activeTab = ref('mine')
const semester = ref(currentSemester())
const className = ref('')
const adminStudentNo = ref('')
const loading = ref(false)
const timetable = ref(null)

// 周视图网格:同一 (day, 起始节) 的多条排课合并一格,跨节次课程用 rowspan 合并
const grid = ref({})

function buildGrid(entries) {
  const byCell = {}
  const covered = new Set()
  for (const entry of entries) {
    const key = `${entry.dayOfWeek}-${entry.sectionStart}`
    if (!byCell[key]) byCell[key] = []
    byCell[key].push(entry)
  }
  for (const [key, list] of Object.entries(byCell)) {
    const [day] = key.split('-')
    const maxEnd = Math.max(...list.map((e) => e.sectionEnd))
    for (let no = list[0].sectionStart + 1; no <= maxEnd; no++) {
      covered.add(`${day}-${no}`)
    }
    byCell[key] = { entries: list, rowspan: maxEnd - list[0].sectionStart + 1 }
  }
  return { byCell, covered }
}

function cellEntries(day, no) {
  const cell = grid.value.byCell?.[`${day}-${no}`]
  return cell ? cell.entries : []
}

function cellRowspan(day, no) {
  const cell = grid.value.byCell?.[`${day}-${no}`]
  return cell ? cell.rowspan : 1
}

function isCovered(day, no) {
  return grid.value.covered?.has(`${day}-${no}`) || false
}

onMounted(loadTimetable)

/** 导出标题按视角区分(2026-12-15 拍板):班级课表/学生课表(管理员代查)/我的课表 */
function exportTitle() {
  if (activeTab.value === 'class') {
    return `班级课表（${timetable.value.ownerName}）`
  }
  if (store.user?.role === 'ADMIN') {
    return `学生课表（${timetable.value.ownerName}）`
  }
  return '我的课表'
}

function esc(value) {
  return String(value ?? '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
}

/** 课表导出(2026-12-15 拍板):Excel 文件,版式与页面周视图一致,跨节次课程合并单元格 */
function exportTimetable() {
  const t = timetable.value
  if (!t) {
    return
  }
  const rows = []
  rows.push(
    `<tr><td colspan="8" style="font-size:16px;font-weight:bold;text-align:center;height:28px">`
    + `${esc(exportTitle())}（${esc(t.semester)}）</td></tr>`,
  )
  rows.push(
    `<tr><td colspan="8" style="text-align:center;height:22px">姓名：${esc(t.ownerName)}`
    + `&nbsp;&nbsp;导出时间：${esc(new Date().toLocaleString('zh-CN', { hour12: false }))}</td></tr>`,
  )
  rows.push(
    `<tr><th style="width:90px;background:#fafafa">节次</th>`
    + DAYS.map((day) => `<th style="background:#fafafa">${day.label}</th>`).join('') + '</tr>',
  )
  for (const sec of t.sections) {
    let row =
      `<tr><td style="background:#fafafa;font-size:12px">第 ${sec.no} 节<br>` +
      `${esc(sec.startTime)}-${esc(sec.endTime)}</td>`
    for (const day of DAYS) {
      if (isCovered(day.no, sec.no)) {
        continue
      }
      const content = cellEntries(day.no, sec.no)
        .map(
          (entry) =>
            `<div style="margin:2px 0;text-align:center"><b>${esc(entry.courseName)}</b><br>` +
            `${esc(entry.teacherName)}<br>${esc(entry.venueName)}<br>周次 ${esc(entry.weeks)}</div>`,
        )
        .join('')
      const span = cellRowspan(day.no, sec.no)
      row += `<td${span > 1 ? ` rowspan="${span}"` : ''} style="vertical-align:top">${content}</td>`
    }
    rows.push(row + '</tr>')
  }
  const html =
    '<html xmlns:o="urn:schemas-microsoft-com:office:office" xmlns:x="urn:schemas-microsoft-com:office:excel">'
    + '<head><meta charset="UTF-8"></head><body>'
    + `<table border="1" cellspacing="0" style="border-collapse:collapse;font-family:SimSun;font-size:12px">`
    + rows.join('') + '</table></body></html>'
  const blob = new Blob(['\ufeff', html], { type: 'application/vnd.ms-excel;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = `${exportTitle().replace(/[（）]/g, '')}_${t.semester}.xls`
  link.click()
  URL.revokeObjectURL(url)
}

async function loadTimetable() {
  if (!semester.value) return
  if (activeTab.value === 'class' && !className.value.trim()) {
    timetable.value = null
    return
  }
  loading.value = true
  try {
    let data
    if (activeTab.value === 'class') {
      data = await classTimetable({ className: className.value.trim(), semester: semester.value })
    } else if (store.user?.role === 'TEACHER') {
      data = await teacherTimetable({ semester: semester.value })
    } else if (store.user?.role === 'ADMIN') {
      // 管理员(C-12):按学号代查学生课表;未输学号时接口报参数缺失,由拦截器提示
      data = await studentTimetable({ semester: semester.value, studentNo: adminStudentNo.value.trim() })
    } else {
      data = await studentTimetable({ semester: semester.value })
    }
    timetable.value = data
    grid.value = buildGrid(data.entries || [])
  } catch {
    // 错误提示由 axios 拦截器统一处理
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.toolbar {
  margin-bottom: 8px;
}

.toolbar :deep(.ant-tabs-nav) {
  margin-bottom: 0;
}

.filters {
  display: flex;
  gap: 8px;
  align-items: center;
  margin-bottom: 16px;
  flex-wrap: wrap;
}

.timetable-head {
  margin-bottom: 12px;
}

.week-table {
  width: 100%;
  border-collapse: collapse;
  table-layout: fixed;
}

.week-table th,
.week-table td {
  border: 1px solid #f0f0f0;
  text-align: center;
  vertical-align: middle;
  padding: 6px 4px;
}

/* 每节行最小高度:保证跨节次(rowspan)课程卡有足够空间落在格内,不把行撑乱 */
.week-table tbody td {
  height: 56px;
}

/* 课程格顶部对齐:卡片与起始节行顶对齐,视觉上落在格子内而非悬在两行之间 */
.week-table td.course-cell {
  vertical-align: top;
}

.section-col {
  width: 90px;
}

.day-col {
  background: #fafafa;
  font-weight: 600;
  padding: 8px 0;
}

.section-cell {
  background: #fafafa;
  font-size: 12px;
  color: #595959;
}

.sec-no {
  font-weight: 600;
  color: #262626;
}

.sec-time {
  margin-top: 2px;
}

.course-cell.empty {
  background: #fff;
}

.course-item {
  background: #e6f4ff;
  border: 1px solid #91caff;
  border-radius: 6px;
  padding: 4px 4px;
  margin: 2px 0;
  display: flex;
  flex-direction: column;
  justify-content: center;
  line-height: 1.3;
}

.course-name {
  font-weight: 600;
  font-size: 13px;
  word-break: break-all;
}

.course-meta {
  font-size: 12px;
  color: #595959;
  line-height: 1.3;
}
</style>
