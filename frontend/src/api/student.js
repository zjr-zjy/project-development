import request from '../utils/request'

export function listStudents(params) {
  return request.get('/students', { params })
}

export function createStudent(payload) {
  return request.post('/students', payload)
}

export function updateStudent(id, payload) {
  return request.put(`/students/${id}`, payload)
}

export function changeStudentStatus(id, payload) {
  return request.patch(`/students/${id}/status`, payload)
}

export function importStudents(formData) {
  return request.post('/students/import', formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
  })
}

export function getMyProfile() {
  return request.get('/students/me')
}
