<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { message } from 'ant-design-vue'
import { createTeacher, updateTeacher } from '../../api/teacher'
import { listColleges } from '../../api/master'

const props = defineProps({
  open: { type: Boolean, default: false },
  mode: { type: String, default: 'create' },
  teacher: { type: Object, default: null },
})
const emit = defineEmits(['update:open', 'saved'])

const isEdit = computed(() => props.mode === 'edit')
const saving = ref(false)
const formRef = ref()
const collegeOptions = ref([])

const form = reactive({
  teacherNo: '',
  name: '',
  gender: '男',
  title: '',
  collegeId: undefined,
  qualification: '',
  phone: '',
  email: '',
})

const rules = {
  teacherNo: [
    { required: true, message: '请输入工号' },
    { pattern: /^T\d{5}$/, message: '工号须为 T+学院号(2位)+流水(3位),共 6 位' },
  ],
  name: [
    { required: true, message: '请输入姓名' },
    { max: 50, message: '姓名长度不能超过50' },
  ],
  gender: [{ required: true, message: '请选择性别' }],
  collegeId: [{ required: true, message: '请选择所属学院' }],
  title: [{ max: 50, message: '职称长度不能超过50' }],
  qualification: [{ max: 200, message: '任教资格说明不能超过200字' }],
  phone: [{ pattern: /^1\d{10}$/, message: '手机号格式不正确(11位,1开头)' }],
  email: [{ max: 100, message: '邮箱长度不能超过100' }],
}

onMounted(async () => {
  try {
    const data = await listColleges()
    collegeOptions.value = (data.items || data || [])
      .filter((c) => c.type !== '教务处')
      .map((c) => ({ value: c.id, label: `${c.collegeNo} ${c.name}` }))
  } catch {
    // 拦截器统一提示
  }
})

watch(
  () => props.open,
  (open) => {
    if (!open) return
    if (isEdit.value && props.teacher) {
      form.teacherNo = props.teacher.teacherNo
      form.name = props.teacher.name
      form.gender = props.teacher.gender
      form.title = props.teacher.title || ''
      form.collegeId = props.teacher.collegeId ? String(props.teacher.collegeId) : undefined
      form.qualification = props.teacher.qualification || ''
      form.phone = ''
      form.email = ''
    } else {
      form.teacherNo = ''
      form.name = ''
      form.gender = '男'
      form.title = ''
      form.collegeId = undefined
      form.qualification = ''
      form.phone = ''
      form.email = ''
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
    // 提交前去除首尾空格:工号等字段常从剪贴板粘贴,不可见字符会导致后端 @Pattern 校验失败(9000)
    const payload = {
      name: (form.name || '').trim(),
      gender: form.gender,
      title: (form.title || '').trim(),
      collegeId: form.collegeId,
      qualification: (form.qualification || '').trim(),
      phone: (form.phone || '').trim(),
      email: (form.email || '').trim(),
    }
    if (isEdit.value) {
      // 工号不可修改:编辑态不提交 teacherNo(后端也会忽略)
      await updateTeacher(props.teacher.id, payload)
      message.success('教师信息已更新')
    } else {
      await createTeacher({ ...payload, teacherNo: (form.teacherNo || '').trim() })
      message.success('教师已创建,登录账户同步创建(初始密码为工号后6位)')
    }
    emit('saved')
  } catch {
    // 拦截器统一提示(3001 工号已存在 / 9000 归属与工号校验)
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <a-drawer :open="open" :title="isEdit ? '编辑教师' : '新增教师'" :width="520" destroy-on-close
    @close="emit('update:open', false)">
    <a-form ref="formRef" layout="vertical" :model="form" :rules="rules">
      <a-form-item label="工号" name="teacherNo">
        <a-input v-model:value="form.teacherNo" :disabled="isEdit" placeholder="T+学院号(2位)+流水(3位),如 T01001" />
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
      <a-form-item label="所属学院" name="collegeId" extra="B-12 起新教师强制归属;院系文本由学院名落库">
        <a-select v-model:value="form.collegeId" :options="collegeOptions" placeholder="选择学院" show-search
          option-filter-prop="label" />
      </a-form-item>
      <a-form-item label="职称(选填)" name="title">
        <a-input v-model:value="form.title" placeholder="如 讲师/副教授" />
      </a-form-item>
      <a-form-item label="任教资格(选填)" name="qualification">
        <a-textarea v-model:value="form.qualification" :rows="3" :maxlength="200" show-count
          placeholder="任教范围或专业方向说明" />
      </a-form-item>
      <a-form-item label="手机号(选填)" name="phone">
        <a-input v-model:value="form.phone" placeholder="11 位,1 开头" />
      </a-form-item>
      <a-form-item label="邮箱(选填)" name="email">
        <a-input v-model:value="form.email" placeholder="≤100 字符" />
      </a-form-item>
      <a-form-item v-if="!isEdit">
        <a-alert type="info" show-icon
          message="创建成功后系统将同步创建登录账户:用户名为工号,初始密码为工号后6位,请提醒教师尽快修改。" />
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

