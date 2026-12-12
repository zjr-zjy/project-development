import { createRouter, createWebHistory } from 'vue-router'
import { useUserStore } from '../stores/user'
import LoginView from '../views/login/LoginView.vue'
import MainLayout from '../layouts/MainLayout.vue'
import AccountManageView from '../views/admin/AccountManageView.vue'
import StudentList from '../views/student/StudentList.vue'
import TeacherList from '../views/teacher/TeacherList.vue'
import MasterDataView from '../views/master/MasterDataView.vue'
import CourseList from '../views/course/CourseList.vue'
import TeacherCourses from '../views/course/TeacherCourses.vue'
import MyCoursesView from '../views/enrollment/MyCoursesView.vue'
import AdminEnrollmentsView from '../views/enrollment/AdminEnrollmentsView.vue'
import ProfileView from '../views/profile/ProfileView.vue'
import TeacherGradeEntry from '../views/grade/TeacherGradeEntry.vue'
import StudentGrades from '../views/grade/StudentGrades.vue'
import AdminGradeQuery from '../views/grade/AdminGradeQuery.vue'
import AdminGradeStatistics from '../views/grade/AdminGradeStatistics.vue'
import ApplicationCenterView from '../views/application/ApplicationCenterView.vue'
import AdminReviewView from '../views/application/AdminReviewView.vue'
import RosterPrintView from '../views/application/RosterPrintView.vue'
import VenueAdminView from '../views/admin/VenueAdminView.vue'
import ScheduleAdminView from '../views/admin/ScheduleAdminView.vue'
import SemesterConfigView from '../views/admin/SemesterConfigView.vue'
import TimetableView from '../views/course/TimetableView.vue'
import FreeVenueView from '../views/course/FreeVenueView.vue'
import AdminAuditLogView from '../views/admin/AdminAuditLogView.vue'

const routes = [
  {
    path: '/login',
    name: 'login',
    component: LoginView,
    meta: { public: true },
  },
  {
    path: '/',
    component: MainLayout,
    children: [
      {
        path: 'admin/users',
        name: 'admin-users',
        component: AccountManageView,
        meta: { title: '账户管理', roles: ['ADMIN'] },
      },
      {
        path: 'admin/students',
        name: 'admin-students',
        component: StudentList,
        meta: { title: '学籍管理', roles: ['ADMIN'] },
      },
      {
        path: 'admin/teachers',
        name: 'admin-teachers',
        component: TeacherList,
        meta: { title: '教师管理', roles: ['ADMIN'] },
      },
      {
        path: 'admin/courses',
        name: 'admin-courses',
        component: CourseList,
        meta: { title: '课程管理', roles: ['ADMIN'], owner: 'C' },
      },
      {
        path: 'teaching/courses',
        name: 'teaching-courses',
        component: TeacherCourses,
        meta: { title: '任教课程', roles: ['TEACHER'], owner: 'C' },
      },
      {
        path: 'admin/enrollments',
        name: 'admin-enrollments',
        component: AdminEnrollmentsView,
        meta: { title: '选课管理', roles: ['ADMIN'], owner: 'D' },
      },
      {
        path: 'admin/grades',
        name: 'admin-grades',
        component: AdminGradeQuery,
        meta: { title: '成绩管理', roles: ['ADMIN'], owner: 'E' },
      },
      {
        path: 'admin/grade-statistics',
        name: 'admin-grade-statistics',
        component: AdminGradeStatistics,
        meta: { title: '成绩统计', roles: ['ADMIN', 'TEACHER'], owner: 'E' },
      },
      {
        path: 'admin/venues',
        name: 'venue-admin',
        component: VenueAdminView,
        meta: { title: '场地管理', roles: ['ADMIN'], owner: 'C' },
      },
      {
        path: 'admin/schedules',
        name: 'schedule-admin',
        component: ScheduleAdminView,
        meta: { title: '排课管理', roles: ['ADMIN'], owner: 'C' },
      },
      {
        path: 'admin/semester-configs',
        name: 'admin-semester-configs',
        component: SemesterConfigView,
        meta: { title: '学期配置', roles: ['ADMIN'], owner: 'C' },
      },
      {
        path: 'admin/master-data',
        name: 'master-data',
        component: MasterDataView,
        meta: { title: '主数据', roles: ['ADMIN'] },
      },
      {
        path: 'applications',
        name: 'application-center',
        component: ApplicationCenterView,
        meta: { title: '申请中心', roles: ['TEACHER', 'STUDENT'], owner: 'D' },
      },
      {
        path: 'admin/application-review',
        name: 'admin-application-review',
        component: AdminReviewView,
        meta: { title: '申请审核', roles: ['ADMIN'], owner: 'D' },
      },
      {
        path: 'admin/audit-logs',
        name: 'admin-audit-logs',
        component: AdminAuditLogView,
        meta: { title: '审计日志', roles: ['ADMIN'] },
      },
      {
        path: 'teaching/roster/:courseId',
        name: 'roster-print',
        component: RosterPrintView,
        meta: { title: '点名册打印', roles: ['TEACHER'], owner: 'D' },
      },
      {
        path: 'free-venues',
        name: 'free-venues',
        component: FreeVenueView,
        meta: { title: '空教室查询', roles: ['ADMIN', 'TEACHER', 'STUDENT'], owner: 'C' },
      },
      {
        path: 'my-timetable',
        name: 'my-timetable',
        component: TimetableView,
        meta: { title: '我的课表', roles: ['STUDENT', 'TEACHER', 'ADMIN'], owner: 'C' },
      },
      {
        path: 'profile',
        name: 'profile',
        component: ProfileView,
        meta: { title: '个人档案', roles: ['STUDENT', 'TEACHER'] },
      },
      {
        path: 'my-courses',
        name: 'my-courses',
        component: MyCoursesView,
        meta: { title: '我的课程', roles: ['STUDENT', 'TEACHER'], owner: 'D' },
      },
      {
        path: 'my-grades',
        name: 'my-grades',
        component: StudentGrades,
        meta: { title: '我的成绩', roles: ['STUDENT'], owner: 'E' },
      },
      {
        path: 'grade-input',
        name: 'grade-input',
        component: TeacherGradeEntry,
        meta: { title: '成绩录入', roles: ['TEACHER'], owner: 'E' },
      },
    ],
  },
  {
    path: '/:pathMatch(.*)*',
    redirect: '/',
  },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
})

router.beforeEach(async (to) => {
  const store = useUserStore()

  if (to.meta.public) {
    if (store.isLoggedIn && to.path === '/login') {
      return store.homePath
    }
    return true
  }

  if (!store.isLoggedIn) {
    try {
      await store.fetchMe()
    } catch {
      return { path: '/login', query: { redirect: to.fullPath } }
    }
  }

  if (to.path === '/') {
    return store.homePath
  }

  const roles = to.meta.roles
  if (roles && !roles.includes(store.user.role)) {
    return store.homePath
  }

  return true
})

export default router
