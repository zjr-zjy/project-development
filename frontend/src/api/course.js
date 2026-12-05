import request from '../utils/request'

export function listCourses(params) {
  return request.get('/courses', { params })
}

export function getCourse(id) {
  return request.get(`/courses/${id}`)
}

export function createCourse(payload) {
  return request.post('/courses', payload)
}

export function updateCourse(id, payload) {
  return request.put(`/courses/${id}`, payload)
}

export function changeCourseStatus(id, payload) {
  return request.patch(`/courses/${id}/status`, payload)
}

export function recountCourse(id) {
  return request.post(`/courses/${id}/recount`)
}

export function listCourseOptions(params) {
  return request.get('/courses/options', { params })
}

export function listTeachingCourses(params) {
  return request.get('/courses/teaching', { params })
}
