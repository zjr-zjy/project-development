import request from '../utils/request'

/**
 * 选课接口封装(D-07,角色 D)。
 * 学生:可选课程、选课、退课、我的选课;教师/管理员:课程名单;管理员:名单导出。
 */
export function listAvailableCourses(params) {
  return request.get('/enrollments/available', { params })
}

export function enrollCourse(courseId) {
  return request.post('/enrollments', { courseId })
}

export function dropEnrollment(enrollmentId) {
  return request.post(`/enrollments/${enrollmentId}/drop`)
}

export function listMyEnrollments(params) {
  return request.get('/enrollments/my', { params })
}

/**
 * 循环取全部分页"我的选课"(二期验收走查加固):可选课程页计算已选学分合计用,
 * 避免固定 size 截断导致额度判断不准。semester 可选,缺省由后端取当前学期。
 */
export async function listAllMyEnrollments(semester) {
  const collected = []
  let page = 1
  let total = 0
  do {
    const params = { page, size: 100 }
    if (semester) {
      params.semester = semester
    }
    const data = await listMyEnrollments(params)
    total = data.total || 0
    collected.push(...(data.items || []))
    page += 1
  } while (collected.length < total && page <= 50)
  return collected
}

export function listCourseRoster(courseId, params) {
  return request.get(`/enrollments/course/${courseId}`, { params })
}

/**
 * 名单导出(仅管理员):blob 下载,xlsx 工作簿(带布局留白),文件名从 Content-Disposition 解析,缺省按课程编号命名。
 */
export async function exportCourseRoster(courseId, courseNo) {
  const response = await request.get(`/enrollments/course/${courseId}/export`, {
    responseType: 'blob',
  })
  const blob = new Blob([response], {
    type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
  })
  const url = window.URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = `选课名单-${courseNo || courseId}.xlsx`
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  window.URL.revokeObjectURL(url)
}
