<script setup>
import { computed, onMounted, ref } from 'vue'
import { useUserStore } from '../../stores/user'
import { getMyProfile as getStudentProfile } from '../../api/student'
import { getMyProfile as getTeacherProfile } from '../../api/teacher'

const STATUS_COLOR = { 在读: 'green', 休学: 'orange', 退学: 'red', 毕业: 'blue', 在职: 'green', 停用: 'red' }

const store = useUserStore()
const loading = ref(false)
const profile = ref(null)

const isStudent = computed(() => store.user?.role === 'STUDENT')
const isTeacher = computed(() => store.user?.role === 'TEACHER')

const items = computed(() => {
  const p = profile.value
  if (!p) return []
  if (isStudent.value) {
    return [
      { label: '学号', value: p.studentNo },
      { label: '姓名', value: p.name },
      { label: '性别', value: p.gender },
      { label: '班级', value: p.className },
      { label: '班级编码', value: p.classCode || '未登记' },
      { label: '专业', value: p.major },
      { label: '入学年份', value: String(p.gradeYear) },
      { label: '手机号', value: p.phone || '未填写' },
      { label: '邮箱', value: p.email || '未填写' },
      { label: '学籍状态', value: p.status },
      { label: '入学日期', value: p.enrollDate },
    ]
  }
  return [
    { label: '工号', value: p.teacherNo },
    { label: '姓名', value: p.name },
    { label: '性别', value: p.gender },
    { label: '职称', value: p.title || '未填写' },
    { label: '院系', value: p.department },
    { label: '任教资格', value: p.qualification || '未填写' },
    { label: '手机号', value: p.phone || '未填写' },
    { label: '邮箱', value: p.email || '未填写' },
    { label: '状态', value: p.status },
  ]
})

onMounted(async () => {
  loading.value = true
  try {
    profile.value = isStudent.value ? await getStudentProfile() : await getTeacherProfile()
  } catch {
    // 拦截器统一提示
  } finally {
    loading.value = false
  }
})
</script>

<template>
  <div class="page">
    <a-card :bordered="false">
      <template #title>个人档案</template>
      <a-spin :spinning="loading">
        <a-empty v-if="!profile && !loading" description="仅学生与教师可查看个人档案" />
        <a-descriptions v-else :column="2" bordered size="middle">
          <a-descriptions-item v-for="item in items" :key="item.label" :label="item.label">
            <a-tag v-if="item.label === '学籍状态' || item.label === '状态'"
              :color="STATUS_COLOR[item.value] || 'default'">
              {{ item.value }}
            </a-tag>
            <span v-else>{{ item.value }}</span>
          </a-descriptions-item>
        </a-descriptions>
      </a-spin>
    </a-card>
  </div>
</template>

<style scoped>
.page {
  max-width: 860px;
  margin: 0 auto;
}
</style>
