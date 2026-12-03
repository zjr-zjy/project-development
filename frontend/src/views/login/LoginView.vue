<script setup>
import { onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { message } from 'ant-design-vue'
import { LockOutlined, UserOutlined } from '@ant-design/icons-vue'
import { getCsrf } from '../../api/auth'
import { useUserStore } from '../../stores/user'

const router = useRouter()
const route = useRoute()
const store = useUserStore()

const loading = ref(false)
const form = reactive({
  username: '',
  password: '',
})

// 先取一次 CSRF Token,确保 XSRF-TOKEN Cookie 存在,登录 POST 才能通过 CSRF 校验
onMounted(() => {
  getCsrf().catch(() => {})
})

async function onFinish() {
  loading.value = true
  try {
    await store.login({
      username: form.username.trim(),
      password: form.password,
    })
    message.success('登录成功')
    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : ''
    router.replace(redirect || store.homePath)
  } catch {
    // 错误提示由 axios 拦截器统一弹出(账号密码错误、锁定、禁用等)
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="login-page">
    <div class="login-card">
      <div class="brand">
        <div class="brand-mark">教</div>
        <h1>学校教务管理系统</h1>
        <p>学籍 · 教师 · 课程 · 选课 · 成绩</p>
      </div>
      <a-form :model="form" layout="vertical" @finish="onFinish">
        <a-form-item
          name="username"
          :rules="[{ required: true, message: '请输入用户名' }]"
        >
          <a-input
            v-model:value="form.username"
            size="large"
            placeholder="学号 / 工号 / 管理员账号"
            autocomplete="username"
            allow-clear
          >
            <template #prefix><UserOutlined /></template>
          </a-input>
        </a-form-item>
        <a-form-item
          name="password"
          :rules="[{ required: true, message: '请输入密码' }]"
        >
          <a-input-password
            v-model:value="form.password"
            size="large"
            placeholder="密码"
            autocomplete="current-password"
          >
            <template #prefix><LockOutlined /></template>
          </a-input-password>
        </a-form-item>
        <a-button
          type="primary"
          html-type="submit"
          size="large"
          block
          :loading="loading"
        >
          登 录
        </a-button>
      </a-form>
      <p class="tip">账号由管理员创建,忘记密码请联系管理员重置</p>
    </div>
  </div>
</template>

<style scoped>
.login-page {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  background: linear-gradient(135deg, #1d39c4 0%, #2f54eb 45%, #597ef7 100%);
  padding: 24px;
}

.login-card {
  width: 100%;
  max-width: 400px;
  background: #fff;
  border-radius: 12px;
  padding: 40px 36px 28px;
  box-shadow: 0 18px 50px rgba(0, 0, 0, 0.25);
}

.brand {
  text-align: center;
  margin-bottom: 28px;
}

.brand-mark {
  width: 52px;
  height: 52px;
  margin: 0 auto 12px;
  border-radius: 14px;
  background: #2f54eb;
  color: #fff;
  font-size: 28px;
  font-weight: 600;
  line-height: 52px;
}

.brand h1 {
  font-size: 22px;
  margin: 0 0 6px;
}

.brand p {
  margin: 0;
  color: #8c8c8c;
  font-size: 13px;
}

.tip {
  margin: 18px 0 0;
  text-align: center;
  color: #bfbfbf;
  font-size: 12px;
}
</style>
