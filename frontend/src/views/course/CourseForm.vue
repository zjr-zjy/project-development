<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { message } from 'ant-design-vue'
import { createCourse, updateCourse } from '../../api/course'
import { listTeacherOptions } from '../../api/teacher'

const props = defineProps({
  open: { type: Boolean, default: false },
  mode: { type: String, default: 'create' }, // create | edit
  course: { type: Object, default: null },
})
const emit = defineEmits(['update:open', 'saved'])

const CATEGORIES = ['必修', '选修', '限选']

// 学期下拉:以当前学期为中心前后各 2 学年,避免手输格式不一致
function currentSemester(date = new Date()) {
  const year = date.getFullYear()
  const month = date.getMonth() + 1
  if (month >= 9) return `${year}-${year + 1}-1`
  if (month === 1) return `${year - 1}-${year}-1`
  return `${year - 1}-${year}-2`
}
const semesterOptions = computed(() => {
  const [start] = currentSemester().split('-')
  const startYear = Number(start)
  const list = []
  for (let y = startYear - 2; y <= startYear + 2; y++) {
    list.push(`${y}-${y + 1}-1`, `${y}-${y + 1}-2`)
  }
  return list.map((s) => ({ value: s, label: s }))
})

const teacherOptions = ref([])
const saving = ref(false)
const formRef = ref()

const form = reactive({
  courseNo: '',
  name: '',
  credits: 3.0,
  hours: 48,
  category: '必修',
  semester: currentSemester(),
  capacity: 60,
  teacherId: undefined,
  description: '',
})

const rules = {
  courseNo: [{ required: true, message: '请输入课程编号' }, { max: 20, message: '不超过 20 字符' }],
  name: [{ required: true, message: '请输入课程名称' }, { max: 100, message: '不超过 100 字符' }],
  credits: [{ required: true, message: '请输入学分' }],
  hours: [{ required: true, message: '请输入学时' }],
  category: [{ required: true, message: '请选择课程类别' }],
  semester: [{ required: true, message: '请选择开课学期' }],
  capacity: [{ required: true, message: '请输入选课容量' }],
  teacherId: [{ required: true, message: '请选择任课教师' }],
}

watch(
  () => props.open,
  (open) => {
    if (!open) return
    loadTeachers()
    if (props.mode === 'edit' && props.course) {
      Object.assign(form, {
        courseNo: props.course.courseNo,
        name: props.course.name,
        credits: Number(props.course.credits),
        hours: props.course.hours,
        category: props.course.category,
        semester: props.course.semester,
        capacity: props.course.capacity,
        teacherId: props.course.teacherId,
        description: props.course.description || '',
      })
    } else {
      Object.assign(form, {
        courseNo: '',
        name: '',
        credits: 3.0,
        hours: 48,
        category: '必修',
        semester: currentSemester(),
        capacity: 60,
        teacherId: undefined,
        description: '',
      })
    }
  },
)

async function loadTeachers() {
  try {
    const items = await listTeacherOptions()
    teacherOptions.value = (items || []).map((t) => ({
      value: t.id,
      label: `${t.teacherNo} ${t.name}(${t.department})`,
    }))
  } catch {
    // 拦截器统一提示
  }
}

async function handleOk() {
  try {
    await formRef.value.validate()
  } catch {
    return
  }
  saving.value = true
  try {
    if (props.mode === 'create') {
      await createCourse({ ...form, teacherId: String(form.teacherId) })
      message.success('课程已创建,状态为待开放')
    } else {
      // courseNo、semester 不可修改,编辑接口忽略
      await updateCourse(props.course.id, {
        name: form.name,
        credits: form.credits,
        hours: form.hours,
        category: form.category,
        capacity: form.capacity,
        teacherId: String(form.teacherId),
        description: form.description,
      })
      message.success('课程已保存')
    }
    emit('saved')
    emit('update:open', false)
  } catch {
    // 4001/4002/4004/4005/9000 由拦截器统一提示
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <a-modal
    :open="open"
    :title="mode === 'create' ? '新增课程' : '编辑课程'"
    :confirm-loading="saving"
    ok-text="保存"
    cancel-text="取消"
    :width="560"
    @ok="handleOk"
    @update:open="(v) => emit('update:open', v)"
  >
    <a-form ref="formRef" :model="form" :rules="rules" layout="vertical">
      <a-row :gutter="12">
        <a-col :span="12">
          <a-form-item label="课程编号" name="courseNo">
            <a-input v-model:value="form.courseNo" :disabled="mode === 'edit'" placeholder="学校统一编号" />
          </a-form-item>
        </a-col>
        <a-col :span="12">
          <a-form-item label="课程名称" name="name">
            <a-input v-model:value="form.name" placeholder="课程名称" />
          </a-form-item>
        </a-col>
        <a-col :span="12">
          <a-form-item label="学分(0.5~10)" name="credits">
            <a-input-number v-model:value="form.credits" :min="0.5" :max="10" :step="0.5" style="width: 100%" />
          </a-form-item>
        </a-col>
        <a-col :span="12">
          <a-form-item label="学时(正整数)" name="hours">
            <a-input-number v-model:value="form.hours" :min="1" :step="2" style="width: 100%" />
          </a-form-item>
        </a-col>
        <a-col :span="12">
          <a-form-item label="课程类别" name="category">
            <a-select v-model:value="form.category" :options="CATEGORIES.map((c) => ({ value: c, label: c }))" />
          </a-form-item>
        </a-col>
        <a-col :span="12">
          <a-form-item label="开课学期" name="semester">
            <a-select v-model:value="form.semester" :options="semesterOptions" :disabled="mode === 'edit'" show-search />
          </a-form-item>
        </a-col>
        <a-col :span="12">
          <a-form-item label="选课容量" name="capacity">
            <a-input-number v-model:value="form.capacity" :min="1" style="width: 100%" />
          </a-form-item>
        </a-col>
        <a-col :span="12">
          <a-form-item label="任课教师(仅在职)" name="teacherId">
            <a-select
              v-model:value="form.teacherId"
              :options="teacherOptions"
              show-search
              option-filter-prop="label"
              placeholder="按工号/姓名搜索"
            />
          </a-form-item>
        </a-col>
        <a-col :span="24">
          <a-form-item label="课程简介" name="description">
            <a-textarea v-model:value="form.description" :rows="3" :maxlength="2000" />
          </a-form-item>
        </a-col>
      </a-row>
      <p class="form-hint">
        {{ mode === 'edit' ? '课程编号与学期不可修改;容量不得低于当前已选人数。' : '创建后状态为待开放,需在开课设置中开放选课后学生可见。' }}
      </p>
    </a-form>
  </a-modal>
</template>

<style scoped>
.form-hint {
  color: rgba(0, 0, 0, 0.45);
  font-size: 12px;
  margin: 0;
}
</style>
