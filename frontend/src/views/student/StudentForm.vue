<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { message } from 'ant-design-vue'
import { createStudent, updateStudent } from '../../api/student'

const props = defineProps({
  open: { type: Boolean, default: false },
  mode: { type: String, default: 'create' },
  student: { type: Object, default: null },
})
const emit = defineEmits(['update:open', 'saved'])

const isEdit = computed(() => props.mode === 'edit')
const saving = ref(false)
const formRef = ref()

const form = reactive({
  studentNo: '',
  name: '',
  gender: '男',
  className: '',
  major: '',
  gradeYear: 2024,
  phone: '',
  email: '',
  enrollDate: undefined,
})

const rules = {
  studentNo: [
    { required: true, message: '请输入学号' },
    { max: 20, message: '学号长度不能超过20' },
  ],
  name: [
    { required: true, message: '请输入姓名' },
    { max: 50, message: '姓名长度不能超过50' },
  ],
  gender: [{ required: true, message: '请选择性别' }],
  className: [
    { required: true, message: '请输入班级' },
    { max: 50, message: '班级长度不能超过50' },
  ],
  major: [
    { required: true, message: '请输入专业' },
    { max: 100, message: '专业长度不能超过100' },
  ],
  gradeYear: [
    { required: true, message: '请输入入学年份' },
    { pattern: /^\d{4}$/, message: '入学年份应为4位年份' },
  ],
  phone: [{ pattern: /^1\d{10}$/, message: '手机号格式不正确(11位,1开头)' }],
  email: [{ max: 100, message: '邮箱长度不能超过100' }],
  enrollDate: [{ required: true, message: '请选择入学日期' }],
}

watch(
  () => props.open,
  (open) => {
    if (!open) return
    if (isEdit.value && props.student) {
      form.studentNo = props.student.studentNo
      form.name = props.student.name
      form.gender = props.student.gender
      form.className = props.student.className
      form.major = props.student.major
      form.gradeYear = props.student.gradeYear
      form.phone = ''
      form.email = ''
      form.enrollDate = props.student.enrollDate
    } else {
      form.studentNo = ''
      form.name = ''
      form.gender = '男'
      form.className = ''
      form.major = ''
      form.gradeYear = 2024
      form.phone = ''
      form.email = ''
      form.enrollDate = undefined
    }
    formRef.value?.clearValidate?.()
  },
)

async function submit() {
  try {
    await formRef.value.validate()
  } catch {
    return
  }
  saving.value = true
  try {
    const payload = {
      name: form.name,
      gender: form.gender,
      className: form.className,
      major: form.major,
      gradeYear: Number(form.gradeYear),
      phone: form.phone || '',
      email: form.email || '',
      enrollDate: form.enrollDate,
    }
    if (isEdit.value) {
      // 学号不可修改:编辑态不提交 studentNo(后端也会忽略)
      await updateStudent(props.student.id, payload)
      message.success('学生信息已更新')
    } else {
      await createStudent({ ...payload, studentNo: form.studentNo })
      message.success('学生已创建,登录账户同步创建(初始密码为学号后6位)')
    }
    emit('saved')
  } catch {
    // 拦截器统一提示(2001 学号已存在 / 9000 字段错误)
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <a-drawer :open="open" :title="isEdit ? '编辑学生' : '新增学生'" :width="520" destroy-on-close
    @close="emit('update:open', false)">
    <a-form ref="formRef" layout="vertical" :model="form" :rules="rules">
      <a-form-item label="学号" name="studentNo">
        <a-input v-model:value="form.studentNo" :disabled="isEdit" placeholder="学校统一编制,创建后不可修改" />
      </a-form-item>
      <a-form-item label="姓名" name="name">
        <a-input v-model:value="form.name" placeholder="1-50 字符" />
      </a-form-item>
      <a-form-item label="性别" name="gender">
        <a-radio-group v-model:value="form.gender">
          <a-radio value="男">男</a-radio>
          <a-radio value="女">女</a-radio>
        </a-radio-group>
      </a-form-item>
      <a-form-item label="班级" name="className">
        <a-input v-model:value="form.className" placeholder="如 网工2401" />
      </a-form-item>
      <a-form-item label="专业" name="major">
        <a-input v-model:value="form.major" placeholder="如 网络工程" />
      </a-form-item>
      <a-form-item label="入学年份" name="gradeYear">
        <a-input-number v-model:value="form.gradeYear" :min="1900" :max="2999" style="width: 160px" />
      </a-form-item>
      <a-form-item label="手机号(选填)" name="phone">
        <a-input v-model:value="form.phone" placeholder="11 位,1 开头" />
      </a-form-item>
      <a-form-item label="邮箱(选填)" name="email">
        <a-input v-model:value="form.email" placeholder="≤100 字符" />
      </a-form-item>
      <a-form-item label="入学日期" name="enrollDate">
        <a-date-picker v-model:value="form.enrollDate" value-format="YYYY-MM-DD" style="width: 100%" />
      </a-form-item>
      <a-form-item v-if="!isEdit">
        <a-alert type="info" show-icon
          message="创建成功后系统将同步创建登录账户:用户名为学号,初始密码为学号后 6 位,请提醒学生尽快修改。" />
      </a-form-item>
    </a-form>
    <div class="drawer-footer">
      <a-button style="margin-right: 8px" @click="emit('update:open', false)">取消</a-button>
      <a-button type="primary" :loading="saving" @click="submit">保存</a-button>
    </div>
  </a-drawer>
</template>

<style scoped>
.drawer-footer {
  text-align: right;
  padding-top: 8px;
}
</style>
