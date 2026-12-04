import request from '../utils/request'

export function listTeachers(params) {
  return request.get('/teachers', { params })
}

export function createTeacher(payload) {
  return request.post('/teachers', payload)
}

export function updateTeacher(id, payload) {
  return request.put(`/teachers/${id}`, payload)
}

export function changeTeacherStatus(id, payload) {
  return request.patch(`/teachers/${id}/status`, payload)
}

export function updateTeacherQualification(id, payload) {
  return request.put(`/teachers/${id}/qualification`, payload)
}

export function getMyProfile() {
  return request.get('/teachers/me')
}
