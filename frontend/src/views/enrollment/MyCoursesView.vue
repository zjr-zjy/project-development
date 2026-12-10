<script setup>
import { computed, onMounted, ref } from 'vue'
import { useUserStore } from '../../stores/user'
import { listTeachingCourses } from '../../api/course'
import { listAvailableCourses } from '../../api/enrollment'
import AvailableCourses from './AvailableCourses.vue'
import MyEnrollments from './MyEnrollments.vue'
import CourseRoster from './CourseRoster.vue'

/**
 * 我的课程(D-07,角色 D):学生为「可选课程/我的选课」双标签;
 * 教师为本人任教课程的选课名单。路由 my-courses 为两类角色的默认首页。
 */
const store = useUserStore()
const isStudent = computed(() => store.user?.role === 'STUDENT')

// 教师端:本人任教课程选择
const loadingCourses = ref(false)
const teacherCourses = ref([])
const selectedCourseId = ref('')
const selectedCourse = computed(() =>
  teacherCourses.value.find((course) => String(course.id) === String(selectedCourseId.value)),
)
const activeTab = ref('available')

onMounted(async () => {
  if (isStudent.value) {
    return
  }
  loadingCourses.value = true
  try {
    const data = await listTeachingCourses({ page: 1, size: 100 })
    teacherCourses.value = data.items || []
    if (teacherCourses.value.length > 0) {
      selectedCourseId.value = String(teacherCourses.value[0].id)
    }
  } catch {
    // 错误提示由 axios 拦截器统一处理
  } finally {
    loadingCourses.value = false
  }
})

// 学生端:选课/退课后同步刷新两个标签
const availableRef = ref(null)
const myRef = ref(null)
function refreshAll() {
  availableRef.value?.fetchData?.()
  myRef.value?.fetchData?.()
  // 选课/退课后自动切到"我的选课"标签展示最新状态
  if (isStudent.value) {
    activeTab.value = 'my'
  }
}
</script>

<template>
  <div class="page">
    <a-card v-if="isStudent">
      <a-tabs v-model:active-key="activeTab">
        <a-tab-pane key="available" tab="可选课程">
          <AvailableCourses ref="availableRef" @changed="refreshAll" />
        </a-tab-pane>
        <a-tab-pane key="my" tab="我的选课">
          <MyEnrollments ref="myRef" @changed="refreshAll" />
        </a-tab-pane>
      </a-tabs>
    </a-card>

    <a-card v-else>
      <template #title>课程选课名单</template>
      <div class="toolbar">
        <a-select
          v-model:value="selectedCourseId"
          style="width: 360px"
          placeholder="选择任教课程"
          :loading="loadingCourses"
          :options="teacherCourses.map((course) => ({
            value: String(course.id),
            label: `${course.courseNo} ${course.name}(${course.semester})`,
          }))"
        />
        <span class="hint">仅显示本人任教课程;成绩录入请前往「成绩录入」。</span>
      </div>
      <CourseRoster :course-id="selectedCourseId" />
    </a-card>
  </div>
</template>

<style scoped>
.toolbar {
  display: flex;
  gap: 12px;
  align-items: center;
  margin-bottom: 16px;
  flex-wrap: wrap;
}

.hint {
  color: rgba(0, 0, 0, 0.45);
  font-size: 12px;
}
</style>
