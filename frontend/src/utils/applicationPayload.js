/**
 * 申请单 payload 中文转述(E-16 走查拍板:申请详情不再展示原始 JSON)。
 * 覆盖六类申请:
 * - M 个人信息修改 {fields:[{field,newValue}], reason}
 * - T 调课 / X 停课 {teachingClassId, original:{scheduleId,weekday,startPeriod,weeks},
 *   replacement:{weekday,startPeriod,endPeriod,weeks,venueId}|null, reason}
 * - Y 场地预约 {venueId, bookDate, startPeriod, endPeriod, reason}
 * - C 场地撤销 {bookingId}
 * - R 成绩提交返回 {teachingClassId, reason}
 * 无法识别的结构回退为缩进 JSON。
 */
const FIELD_LABELS = {
  phone: '手机号',
  email: '邮箱',
  title: '职称',
  qualification: '任教资格',
}

const WEEKDAY_LABELS = {
  1: '周一',
  2: '周二',
  3: '周三',
  4: '周四',
  5: '周五',
  6: '周六',
  7: '周日',
}

function periodRange(start, end) {
  if (end !== undefined && end !== null && Number(end) !== Number(start)) {
    return `第${start}-${end}节`
  }
  return `第${start}节`
}

function translatePayload(payload) {
  let p
  try {
    p = JSON.parse(payload)
  } catch {
    return payload
  }
  if (!p || typeof p !== 'object' || Array.isArray(p)) return payload

  const lines = []
  if (Array.isArray(p.fields)) {
    for (const item of p.fields) {
      const label = FIELD_LABELS[item?.field] || item?.field || '未知字段'
      lines.push(`修改${label}:新值「${item?.newValue ?? ''}」`)
    }
  }
  if (p.teachingClassId !== undefined && p.teachingClassId !== null) {
    lines.push(`教学班ID:${p.teachingClassId}`)
  }
  if (p.original && typeof p.original === 'object') {
    const o = p.original
    lines.push(`原排课:${WEEKDAY_LABELS[o.weekday] || o.weekday} ${periodRange(o.startPeriod)} 第${o.weeks}周`)
  }
  if (p.replacement === null && p.original) {
    lines.push('调整方式:停课(该次排课取消,不再补课)')
  } else if (p.replacement && typeof p.replacement === 'object') {
    const r = p.replacement
    const venue = r.venueId ? ` 场地:${r.venueId}` : ''
    lines.push(`调整为:${WEEKDAY_LABELS[r.weekday] || r.weekday} ${periodRange(r.startPeriod, r.endPeriod)} 第${r.weeks}周${venue}`)
  }
  if (p.venueId && p.bookDate) {
    lines.push(`预约场地:${p.venueId}`)
    lines.push(`使用日期:${p.bookDate}`)
    lines.push(`使用节次:${periodRange(p.startPeriod, p.endPeriod)}`)
  } else if (p.venueId !== undefined && p.venueId !== null && !p.bookDate) {
    lines.push(`场地编号:${p.venueId}`)
  }
  if (p.bookingId !== undefined && p.bookingId !== null) {
    lines.push(`撤销场地占用ID:${p.bookingId}`)
  }
  if (p.reason) {
    lines.push(`申请理由:${p.reason}`)
  }
  return lines.length ? lines.join('\n') : JSON.stringify(p, null, 2)
}

export { translatePayload }
