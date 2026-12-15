<script setup>
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Modal, message } from 'ant-design-vue'
import {
  AppstoreOutlined, AuditOutlined, BarChartOutlined, BookOutlined, CalendarOutlined,
  DatabaseOutlined, EditOutlined, FileDoneOutlined, FileProtectOutlined,
  FileSearchOutlined, FileTextOutlined, HomeOutlined, IdcardOutlined, KeyOutlined,
  LogoutOutlined, ProfileOutlined, ReadOutlined, SearchOutlined, SolutionOutlined,
  TableOutlined, TeamOutlined, UserOutlined,
} from '@ant-design/icons-vue'
import { useUserStore } from '../stores/user'
import ChangePasswordModal from '../components/ChangePasswordModal.vue'

const MENU_MAP = {
  // icon: 侧边栏收起后的缩略图标(antd 无图标的菜单项收起时会保留截断文字,2026-12-15 修复)
  'admin-users': { path: '/admin/users', label: '账户管理', icon: UserOutlined },
  'admin-students': { path: '/admin/students', label: '学籍管理', icon: TeamOutlined },
  'admin-teachers': { path: '/admin/teachers', label: '教师管理', icon: IdcardOutlined },
  'admin-courses': { path: '/admin/courses', label: '课程管理', icon: BookOutlined },
  'teaching-courses': { path: '/teaching/courses', label: '任教课程', icon: ReadOutlined },
  'admin-enrollments': { path: '/admin/enrollments', label: '选课管理', icon: SolutionOutlined },
  'admin-grades': { path: '/admin/grades', label: '成绩管理', icon: FileDoneOutlined },
  'admin-grade-statistics': { path: '/admin/grade-statistics', label: '成绩统计', icon: BarChartOutlined },
  'venue-admin': { path: '/admin/venues', label: '场地管理', icon: HomeOutlined },
  'schedule-admin': { path: '/admin/schedules', label: '排课管理', icon: TableOutlined },
  'free-venues': { path: '/free-venues', label: '空教室查询', icon: SearchOutlined },
  'master-data': { path: '/admin/master-data', label: '主数据', icon: DatabaseOutlined },
  'application-center': { path: '/applications', label: '申请中心', icon: FileProtectOutlined },
  'admin-application-review': { path: '/admin/application-review', label: '申请审核', icon: AuditOutlined },
  'admin-audit-logs': { path: '/admin/audit-logs', label: '审计日志', icon: FileSearchOutlined },
  'my-timetable': { path: '/my-timetable', label: '我的课表', icon: CalendarOutlined },
  'profile': { path: '/profile', label: '个人档案', icon: ProfileOutlined },
  'my-courses': { path: '/my-courses', label: '我的课程', icon: AppstoreOutlined },
  'my-grades': { path: '/my-grades', label: '我的成绩', icon: FileTextOutlined },
  'grade-input': { path: '/grade-input', label: '成绩录入', icon: EditOutlined },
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
    items.push({ path: '/profile', label: '个人档案', icon: ProfileOutlined })
  }
  // 任教课程入口(C-07):教师角色本地追加,只读查看本人任教课程
  if (store.user?.role === 'TEACHER' && !items.some((item) => item.path === '/teaching/courses')) {
    items.push({ path: '/teaching/courses', label: '任教课程', icon: ReadOutlined })
  }
  // 空教室查询入口(C-14):全角色本地追加,不依赖后端菜单契约变更(icon 必带,否则收起态截断)
  if (!items.some((item) => item.path === '/free-venues')) {
    items.push({ path: '/free-venues', label: '空教室查询', icon: SearchOutlined })
  }
  // 学期配置入口(2026-12-12 拍板):并入主数据页第 3 Tab,独立菜单移除
  // 我的课表入口(C-12):管理员本地追加,按学号代查学生课表
  if (store.user?.role === 'ADMIN' && !items.some((item) => item.path === '/my-timetable')) {
    items.push({ path: '/my-timetable', label: '我的课表', icon: CalendarOutlined })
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
        <span class="logo-mark">FJUT</span>
        <span v-if="!collapsed" class="logo-text">教务管理系统</span>
      </div>
      <a-menu
        theme="dark"
        mode="inline"
        class="sider-menu"
        :selected-keys="selectedKeys"
        @click="onMenuClick"
      >
        <a-menu-item v-for="item in menuItems" :key="item.path">
          <template #icon>
            <component v-if="item.icon" :is="item.icon" />
            <!-- 兜底:无图标的菜单项收起时显示功能名首字,避免截断文字(2026-12-15 拍板) -->
            <span v-else class="icon-fallback">{{ item.label.charAt(0) }}</span>
          </template>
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
  width: 44px;
  height: 28px;
  border-radius: 6px;
  background: #40a9ff;
  text-align: center;
  line-height: 28px;
  font-size: 10px;
  font-weight: 700;
  letter-spacing: 0.5px;
  color: #fff;
  flex-shrink: 0;
}

.logo-text {
  font-size: 16px;
  font-weight: 600;
  white-space: nowrap;
}

/* 底部折叠触发条(48px)是绝对定位,菜单内容预留空间防止收起/滚动时遮挡末项文字 */
.sider-menu {
  padding-bottom: 56px;
}

/* 无图标菜单项收起态的首字兜底徽标:占位与 antd 图标等宽对齐 */
.icon-fallback {
  display: inline-block;
  width: 14px;
  text-align: center;
  font-weight: 600;
  line-height: 1;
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
