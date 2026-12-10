<template>
  <div class="roster-print">
    <div class="print-toolbar no-print">
      <a-button type="primary" @click="print">打印</a-button>
      <a-button @click="back">返回</a-button>
    </div>

    <a-card v-if="roster" :bordered="false" class="roster-card">
      <div class="roster-header">
        <h2>课程点名册</h2>
        <a-descriptions :column="2" size="small" bordered>
          <a-descriptions-item label="课程编号">{{ roster.courseNo }}</a-descriptions-item>
          <a-descriptions-item label="课程名称">{{ roster.courseName }}</a-descriptions-item>
          <a-descriptions-item label="学期">{{ roster.semester }}</a-descriptions-item>
          <a-descriptions-item label="任课教师">{{ roster.teacherName }}</a-descriptions-item>
          <a-descriptions-item label="选课人数">{{ roster.students.length }}</a-descriptions-item>
          <a-descriptions-item label="打印时间">{{ printTime }}</a-descriptions-item>
        </a-descriptions>
      </div>

      <table class="roster-table">
        <thead>
          <tr>
            <th style="width: 48px">序号</th>
            <th style="width: 130px">学号</th>
            <th>姓名</th>
            <th>班级</th>
            <th style="width: 120px">签到</th>
            <th style="width: 120px">备注</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="(student, index) in roster.students" :key="student.studentNo">
            <td class="center">{{ index + 1 }}</td>
            <td>{{ student.studentNo }}</td>
            <td>{{ student.studentName }}</td>
            <td>{{ student.className }}</td>
            <td></td>
            <td></td>
          </tr>
        </tbody>
      </table>
    </a-card>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { fetchRoster } from '../../api/application'

const route = useRoute()
const router = useRouter()
const roster = ref(null)
const printTime = ref('')

async function load() {
  roster.value = await fetchRoster(route.params.courseId)
  printTime.value = new Date().toLocaleString('zh-CN', { hour12: false })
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
}

.roster-card {
  max-width: 900px;
}

.roster-header h2 {
  text-align: center;
  margin-bottom: 16px;
}

.roster-table {
  width: 100%;
  border-collapse: collapse;
  margin-top: 16px;
}

.roster-table th,
.roster-table td {
  border: 1px solid #333;
  padding: 6px 10px;
  text-align: left;
}

.roster-table th {
  background: #f5f5f5;
  text-align: center;
}

.roster-table td.center {
  text-align: center;
}

/* 打印样式:隐藏工具栏,表格铺满整页 */
@media print {
  .no-print {
    display: none !important;
  }

  .roster-card {
    max-width: none;
  }

  .roster-card :deep(.ant-card-body) {
    padding: 0;
  }
}
</style>
