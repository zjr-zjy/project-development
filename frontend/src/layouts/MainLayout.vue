<script setup>
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Modal, message } from 'ant-design-vue'
import { KeyOutlined, LogoutOutlined, UserOutlined } from '@ant-design/icons-vue'
import { useUserStore } from '../stores/user'
import ChangePasswordModal from '../components/ChangePasswordModal.vue'

const MENU_MAP = {
  'admin-users': { path: '/admin/users', label: '账户管理' },
  'admin-students': { path: '/admin/students', label: '学籍管理' },
  'admin-teachers': { path: '/admin/teachers', label: '教师管理' },
  'admin-courses': { path: '/admin/courses', label: '课程管理' },
  'teaching-courses': { path: '/teaching/courses', label: '任教课程' },
  'admin-enrollments': { path: '/admin/enrollments', label: '选课管理' },
  'admin-grades': { path: '/admin/grades', label: '成绩管理' },
  'admin-grade-statistics': { path: '/admin/grade-statistics', label: '成绩统计' },
  'venue-admin': { path: '/admin/venues', label: '场地管理' },
  'schedule-admin': { path: '/admin/schedules', label: '排课管理' },
  'free-venues': { path: '/free-venues', label: '空教室查询' },
  'master-data': { path: '/admin/master-data', label: '主数据' },
  'application-center': { path: '/applications', label: '申请中心' },
  'admin-application-review': { path: '/admin/application-review', label: '申请审核' },
  'admin-audit-logs': { path: '/admin/audit-logs', label: '审计日志' },
  'my-timetable': { path: '/my-timetable', label: '我的课表' },
  'profile': { path: '/profile', label: '个人档案' },
  'my-courses': { path: '/my-courses', label: '我的课程' },
  'my-grades': { path: '/my-grades', label: '我的成绩' },
  'grade-input': { path: '/grade-input', label: '成绩录入' },
}

const ROLE_LABEL = {
  ADMIN: '管理员',
  TEACHER: '教师',
  STUDENT: '学生',
}

const ROLE_COLOR = {
  ADMIN: 'blue',
  TEACHER: 'green',
  STUDENT: 'orange',
}

const store = useUserStore()
const router = useRouter()
const route = useRoute()
const collapsed = ref(false)
const passwordOpen = ref(false)

const menuItems = computed(() => {
  const items = (store.menus || [])
    .map((key) => MENU_MAP[key])
    .filter(Boolean)
  // 个人档案入口(B-07):学生/教师角色本地追加,不依赖后端菜单契约变更
  const isStudentOrTeacher = ['STUDENT', 'TEACHER'].includes(store.user?.role)
  if (isStudentOrTeacher && !items.some((item) => item.path === '/profile')) {
    items.push({ path: '/profile', label: '个人档案' })
  }
  // 任教课程入口(C-07):教师角色本地追加,只读查看本人任教课程
  if (store.user?.role === 'TEACHER' && !items.some((item) => item.path === '/teaching/courses')) {
    items.push({ path: '/teaching/courses', label: '任教课程' })
  }
  // 空教室查询入口(C-14):全角色本地追加,不依赖后端菜单契约变更
  if (!items.some((item) => item.path === '/free-venues')) {
    items.push({ path: '/free-venues', label: '空教室查询' })
  }
  // 学期配置入口(2026-12-12 拍板):并入主数据页第 3 Tab,独立菜单移除
  // 我的课表入口(C-12):管理员本地追加,按学号代查学生课表
  if (store.user?.role === 'ADMIN' && !items.some((item) => item.path === '/my-timetable')) {
    items.push({ path: '/my-timetable', label: '我的课表' })
  }
  return items
})

const selectedKeys = computed(() => [route.path])
const roleLabel = computed(() => ROLE_LABEL[store.user?.role] || '')
const roleColor = computed(() => ROLE_COLOR[store.user?.role] || 'default')

function onMenuClick({ key }) {
  router.push(key)
}

function onUserMenu({ key }) {
  if (key === 'password') {
    passwordOpen.value = true
  } else if (key === 'logout') {
    confirmLogout()
  }
}

function confirmLogout() {
  Modal.confirm({
    title: '确认退出登录?',
    okText: '退出',
    cancelText: '取消',
    onOk: async () => {
      await store.logout()
      message.success('已退出登录')
      router.replace('/login')
    },
  })
}
</script>

<template>
  <a-layout class="layout">
    <a-layout-sider v-model:collapsed="collapsed" collapsible theme="dark" :width="220" class="sider">
      <div class="logo">
        <span class="logo-mark">教</span>
        <span v-if="!collapsed" class="logo-text">教务管理系统</span>
      </div>
      <a-menu
        theme="dark"
        mode="inline"
        :selected-keys="selectedKeys"
        @click="onMenuClick"
      >
        <a-menu-item v-for="item in menuItems" :key="item.path">
          {{ item.label }}
        </a-menu-item>
      </a-menu>
    </a-layout-sider>

    <a-layout>
      <a-layout-header class="header">
        <div class="page-title">{{ route.meta.title || '' }}</div>
        <a-dropdown placement="bottomRight" :trigger="['click']">
          <a class="user-entry">
            <a-avatar size="small" class="avatar">
              <template #icon><UserOutlined /></template>
            </a-avatar>
            <span class="user-name">{{ store.user?.displayName }}</span>
            <a-tag :color="roleColor">{{ roleLabel }}</a-tag>
          </a>
          <template #overlay>
            <a-menu @click="onUserMenu">
              <a-menu-item key="password">
                <KeyOutlined />
                <span style="margin-left: 6px">修改密码</span>
              </a-menu-item>
              <a-menu-item key="logout">
                <LogoutOutlined />
                <span style="margin-left: 6px">退出登录</span>
              </a-menu-item>
            </a-menu>
          </template>
        </a-dropdown>
      </a-layout-header>

      <a-layout-content class="content">
        <router-view />
      </a-layout-content>

      <a-layout-footer class="footer">学校教务管理系统 · 课程项目</a-layout-footer>
    </a-layout>

    <ChangePasswordModal v-model:open="passwordOpen" />
  </a-layout>
</template>

<style scoped>
.layout {
  min-height: 100vh;
}

/* E-16 走查拍板:侧边栏与标题栏固定(整页 window 滚动,内容区不再分离滚动) */
.sider {
  position: sticky;
  top: 0;
  height: 100vh;
  overflow: auto;
}

.logo {
  height: 56px;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  color: #fff;
  overflow: hidden;
}

.logo-mark {
  width: 28px;
  height: 28px;
  border-radius: 8px;
  background: #2f54eb;
  text-align: center;
  line-height: 28px;
  font-weight: 600;
  flex-shrink: 0;
}

.logo-text {
  font-size: 16px;
  font-weight: 600;
  white-space: nowrap;
}

.header {
  background: #fff;
  padding: 0 24px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.06);
  position: sticky;
  top: 0;
  z-index: 100;
}

.page-title {
  font-size: 17px;
  font-weight: 600;
}

.user-entry {
  display: flex;
  align-items: center;
  gap: 8px;
  color: rgba(0, 0, 0, 0.88);
}

.user-name {
  font-size: 14px;
}

.content {
  margin: 20px 24px;
  min-height: 0;
}

.footer {
  text-align: center;
  color: #bfbfbf;
  padding: 12px 0;
}
</style>

<!-- 全局:列表页工具栏固定在标题栏下方(E-16 走查拍板),覆盖所有页面的 .toolbar -->
<style>
.toolbar {
  position: sticky;
  top: 64px;
  z-index: 30;
  background: #fff;
  padding: 8px 0;
}
</style>
