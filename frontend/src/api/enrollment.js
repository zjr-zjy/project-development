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

export function listCourseRoster(courseId, params) {
  return request.get(`/enrollments/course/${courseId}`, { params })
}

/**
 * 名单导出(仅管理员):blob 下载,文件名从 Content-Disposition 解析,缺省按课程编号命名。
 */
export async function exportCourseRoster(courseId, courseNo) {
  const response = await request.get(`/enrollments/course/${courseId}/export`, {
    responseType: 'blob',
  })
  const blob = new Blob([response], { type: 'text/csv;charset=utf-8' })
  const url = window.URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = `选课名单-${courseNo || courseId}.csv`
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  window.URL.revokeObjectURL(url)
}
