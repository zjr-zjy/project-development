import request from '../utils/request'

/** D-13 申请中心/审核台/点名册 API */
export function submitApplication(type, payload) {
  return request.post('/applications', { type, payload })
}

export function listMyApplications(params) {
  return request.get('/applications/my', { params })
}

/** 我的场地占用(C 类撤销下拉数据源):本人 Y 类申请产生的 ACTIVE 占用 */
export function listMyBookings() {
  return request.get('/applications/my-bookings')
}

export function listAllApplications(params) {
  return request.get('/applications', { params })
}

export function withdrawApplication(appId, reason) {
  return request.post(`/applications/${appId}/withdraw`, { reason })
}

export function reviewApplication(appId, action, reason) {
  return request.post(`/applications/${appId}/review`, { action, reason })
}

export function uploadAttachment(appId, formData) {
  return request.post(`/applications/${appId}/attachments`, formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
  })
}

export function listAttachments(appId) {
  return request.get(`/applications/${appId}/attachments`)
}

/** 点名册(D-12):下载/打印视图数据源 */
export function fetchRoster(courseId) {
  return request.get(`/teaching-classes/${courseId}/roster`)
}

/** 附件下载:同源 Session Cookie 鉴权,直接浏览器打开 */
export function attachmentDownloadUrl(fileId) {
  return `/api/applications/attachments/${fileId}`
}
