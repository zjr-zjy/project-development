<script setup>
import { reactive, ref } from 'vue'
import { message } from 'ant-design-vue'
import { changePassword } from '../api/auth'

const props = defineProps({
  open: { type: Boolean, default: false },
})
const emit = defineEmits(['update:open'])

const loading = ref(false)
const form = reactive({
  oldPassword: '',
  newPassword: '',
  confirmPassword: '',
})

const rules = {
  oldPassword: [{ required: true, message: '请输入原密码' }],
  newPassword: [
    { required: true, message: '请输入新密码' },
    { min: 8, max: 20, message: '新密码长度 8-20 位' },
    {
      pattern: /^(?=.*[A-Za-z])(?=.*\d).+$/,
      message: '新密码须同时包含字母和数字',
    },
  ],
  confirmPassword: [
    { required: true, message: '请再次输入新密码' },
    {
      validator: (_rule, value) => {
        if (value !== form.newPassword) {
          return Promise.reject(new Error('两次输入的新密码不一致'))
        }
        return Promise.resolve()
      },
    },
  ],
}

function close() {
  emit('update:open', false)
  form.oldPassword = ''
  form.newPassword = ''
  form.confirmPassword = ''
}

async function submit() {
  loading.value = true
  try {
    await changePassword({
      oldPassword: form.oldPassword,
      newPassword: form.newPassword,
      confirmPassword: form.confirmPassword,
    })
    message.success('密码修改成功')
    close()
  } catch {
    // 错误提示由 axios 拦截器统一弹出
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <a-modal
    :open="props.open"
    title="修改密码"
    ok-text="确认修改"
    cancel-text="取消"
    :confirm-loading="loading"
    @ok="submit"
    @cancel="close"
  >
    <a-form :model="form" :rules="rules" layout="vertical" style="margin-top: 12px">
      <a-form-item label="原密码" name="oldPassword">
        <a-input-password v-model:value="form.oldPassword" placeholder="请输入原密码" />
      </a-form-item>
      <a-form-item label="新密码" name="newPassword">
        <a-input-password v-model:value="form.newPassword" placeholder="8-20 位,须包含字母和数字" />
      </a-form-item>
      <a-form-item label="确认新密码" name="confirmPassword">
        <a-input-password v-model:value="form.confirmPassword" placeholder="请再次输入新密码" />
      </a-form-item>
    </a-form>
  </a-modal>
</template>
