import request from '../utils/request'

// 场地管理(C-08,仅管理员)
export function listVenues(params) {
  return request.get('/venues', { params })
}

export function createVenue(payload) {
  return request.post('/venues', payload)
}

export function updateVenue(venueId, payload) {
  return request.put(`/venues/${venueId}`, payload)
}

export function changeVenueStatus(venueId, payload) {
  return request.patch(`/venues/${venueId}/status`, payload)
}

export function deleteVenue(venueId) {
  return request.delete(`/venues/${venueId}`)
}
