import request from '../utils/request'

// 排课管理(C-11,仅管理员)
export function listSchedules(params) {
  return request.get('/schedules', { params })
}

export function getSchedule(id) {
  return request.get(`/schedules/${id}`)
}

export function createSchedule(payload) {
  return request.post('/schedules', payload)
}

export function updateSchedule(id, payload) {
  return request.put(`/schedules/${id}`, payload)
}

export function deleteSchedule(id) {
  return request.delete(`/schedules/${id}`)
}

// 三视角课表(C-12):学生/教师查本人,班级课表全部登录角色
export function studentTimetable(params) {
  return request.get('/schedules/student', { params })
}

export function teacherTimetable(params) {
  return request.get('/schedules/teacher', { params })
}

export function classTimetable(params) {
  return request.get('/schedules/class', { params })
}

// 空教室查询(C-13,登录用户)
export function availableVenues(params) {
  return request.get('/schedules/available-venues', { params })
}
