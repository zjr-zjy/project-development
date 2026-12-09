import request from '../utils/request'

export function listColleges() {
  return request.get('/colleges')
}

export function createCollege(payload) {
  return request.post('/colleges', payload)
}

export function updateCollege(id, payload) {
  return request.put(`/colleges/${id}`, payload)
}

export function deleteCollege(id) {
  return request.delete(`/colleges/${id}`)
}

export function listMajors(params) {
  return request.get('/majors', { params })
}

export function createMajor(payload) {
  return request.post('/majors', payload)
}

export function updateMajor(id, payload) {
  return request.put(`/majors/${id}`, payload)
}

export function deleteMajor(id) {
  return request.delete(`/majors/${id}`)
}
