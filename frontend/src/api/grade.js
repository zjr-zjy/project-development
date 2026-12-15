import request from '../utils/request'

/**
 * 成绩接口封装(E-10,角色 E)。
 * 教师:名单/批量保存/发布;学生:本人成绩与绩点;管理员:组合查询/修改/导出;教师与管理员:统计。
 */
export function listGradeRoster(courseId, params) {
  return request.get(`/grades/course/${courseId}`, { params })
}

export function saveGradesBatch(courseId, items) {
  return request.put(`/grades/course/${courseId}/batch`, { items })
}

export function publishGrades(courseId) {
  return request.post(`/grades/course/${courseId}/publish`)
}

export function listMyGrades(params) {
  return request.get('/grades/my', { params })
}

export function getMyGpa() {
  return request.get('/grades/my/gpa')
}

export function adminQueryGrades(params) {
  return request.get('/grades', { params })
}

export function adminModifyGrade(gradeId, payload) {
  return request.patch(`/grades/${gradeId}/admin-modify`, payload)
}

export function getCourseStatistics(courseId) {
  return request.get(`/grades/statistics/course/${courseId}`)
}

export function getClassStatistics(params) {
  return request.get('/grades/statistics/class', { params })
}

// 教师任课班级选项(E-16 走查拍板):仅管理员,按教师(学期可选)返回班级×学期组合
export function getTeacherClasses(params) {
  return request.get('/grades/statistics/teacher-classes', { params })
}

/**
 * 成绩比例配置(E-11/E-14):课程级比例教师与管理员可读写,默认模板仅管理员可写;
 * 前端比例编辑弹窗实时预览加权总评依赖 getEffectiveRatio。
 */
export function getEffectiveRatio(courseId) {
  return request.get(`/grade-ratios/course/${courseId}`)
}

export function setCourseRatio(courseId, weights) {
  return request.put(`/grade-ratios/course/${courseId}`, weights)
}

export function getDefaultRatio() {
  return request.get('/grade-ratios/default')
}

export function setDefaultRatio(weights) {
  return request.put('/grade-ratios/default', weights)
}

/**
 * 成绩单导出(仅管理员):blob 下载,xlsx 工作簿(带布局留白),便于 Excel 直接打开。
 */
export async function exportGradesXlsx(courseId, courseNo) {
  const response = await request.get(`/grades/course/${courseId}/export`, {
    responseType: 'blob',
  })
  const blob = new Blob([response], {
    type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
  })
  const url = window.URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = `成绩单-${courseNo || courseId}.xlsx`
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  window.URL.revokeObjectURL(url)
}
