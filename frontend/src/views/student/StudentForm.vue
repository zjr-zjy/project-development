<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { message } from 'ant-design-vue'
import { createStudent, updateStudent } from '../../api/student'
import { listColleges, listMajors } from '../../api/master'

const props = defineProps({
  open: { type: Boolean, default: false },
  mode: { type: String, default: 'create' },
  student: { type: Object, default: null },
})
const emit = defineEmits(['update:open', 'saved'])

const isEdit = computed(() => props.mode === 'edit')
const saving = ref(false)
const formRef = ref()
const collegeOptions = ref([])
const majorOptions = ref([])

const form = reactive({
  studentNo: '',
  name: '',
  gender: '男',
  className: '',
  major: '',
  collegeNo: undefined,
  majorNo: undefined,
  gradeYear: 2024,
  phone: '',
  email: '',
  enrollDate: undefined,
})

// 编辑态保留学号展示与专业文本,规则仅新增态补学院/专业必填
const rules = computed(() => {
  const base = {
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
  if (isEdit.value) {
    base.studentNo = [{ required: true, message: '请输入学号' }]
  } else {
    base.collegeNo = [{ required: true, message: '请选择所属学院' }]
    base.majorNo = [{ required: true, message: '请选择所属专业' }]
  }
  return base
})

onMounted(async () => {
  try {
    const data = await listColleges()
    collegeOptions.value = (data.items || data || [])
      .filter((c) => c.type !== '教务处')
      .map((c) => ({ value: c.collegeNo, label: `${c.collegeNo} ${c.name}` }))
  } catch {
    // 拦截器统一提示
  }
})

// 学院联动加载该学院专业列表(B-09 主数据,每学院 10 个专业);专业选定回填专业文本与后端校验一致
watch(
  () => form.collegeNo,
  async (no) => {
    form.majorNo = undefined
    form.major = ''
    if (!no) {
      majorOptions.value = []
      return
    }
    try {
      const data = await listMajors({ collegeNo: no, size: 100 })
      majorOptions.value = (data.items || data || []).map((m) => ({
        value: m.majorNo,
        label: `${m.majorNo} ${m.name}`,
        name: m.name,
      }))
    } catch {
      // 拦截器统一提示
    }
  },
)

watch(
  () => form.majorNo,
  (no) => {
    const opt = majorOptions.value.find((o) => o.value === no)
    form.major = opt?.name || ''
  },
)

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
      form.collegeNo = undefined
      form.majorNo = undefined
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
      form.collegeNo = undefined
      form.majorNo = undefined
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
      // 学号不提交,由后端按 学院号+专业号+入学年份+流水 自动生成(与教师工号同构)
      await createStudent({ ...payload, collegeNo: form.collegeNo, majorNo: form.majorNo })
      message.success('学生已创建,学号已自动生成,登录账户同步创建(初始密码为 12345678a)')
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
      <a-form-item v-if="isEdit" label="学号" name="studentNo">
        <a-input v-model:value="form.studentNo" disabled />
      </a-form-item>
      <a-alert v-else class="no-tip" type="info" show-icon
        message="学号无需填写:保存后按所选学院+专业+入学日期自动生成(S+学院号2位+专业号4位+入学年份4位+流水3位)。" />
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
      <a-form-item v-if="!isEdit" label="所属学院" name="collegeNo" extra="学院号(2位)参与学号生成">
        <a-select v-model:value="form.collegeNo" :options="collegeOptions" placeholder="选择学院" show-search
          option-filter-prop="label" />
      </a-form-item>
      <a-form-item v-if="!isEdit" label="所属专业" name="majorNo" extra="专业号(4位)参与学号生成,专业文本随选择回填">
        <a-select v-model:value="form.majorNo" :options="majorOptions" :disabled="!form.collegeNo"
          :placeholder="form.collegeNo ? '选择专业' : '请先选择所属学院'" show-search option-filter-prop="label" />
      </a-form-item>
      <a-form-item v-if="isEdit" label="专业" name="major">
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
      <a-form-item label="入学日期" name="enrollDate" extra="入学年份(4位)参与学号生成">
        <a-date-picker v-model:value="form.enrollDate" value-format="YYYY-MM-DD" style="width: 100%" />
      </a-form-item>
      <a-form-item v-if="!isEdit">
        <a-alert type="info" show-icon
          message="创建成功后系统将同步创建登录账户:用户名为学号,初始密码为 12345678a,请提醒学生尽快修改。" />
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

.no-tip {
  margin-bottom: 16px;
}
</style>
