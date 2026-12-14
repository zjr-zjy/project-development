/**
 * 申请明细的申请内容中文描述。
 * 后端 payload 是各类型申请的结构化 JSON，列表/审核台共用本函数转成简短中文，
 * 不再把 JSON 原文直接显示给用户。
 */

const PROFILE_FIELD_LABELS = {
  phone: '联系电话',
  email: '电子邮箱',
  title: '职称',
  qualification: '任教资格',
}

const WEEKDAY_LABELS = ['', '周一', '周二', '周三', '周四', '周五', '周六', '周日']

function valueOr(value, fallback = '未填写') {
  if (value === null || value === undefined || value === '') return fallback
  return String(value)
}

function parsePayload(payload) {
  if (!payload) return null
  if (typeof payload === 'object') return payload
  try {
    return JSON.parse(payload)
  } catch {
    return null
  }
}

function formatWeekday(day) {
  const n = Number(day)
  if (!Number.isFinite(n) || n < 1 || n > 7) return '星期未填写'
  return WEEKDAY_LABELS[n]
}

function formatPeriods(start, end) {
  if (start === null || start === undefined || start === '') return '节次未填写'
  if (end === null || end === undefined || end === '' || Number(start) === Number(end)) {
    return `第${start}节`
  }
  return `第${start}-${end}节`
}

function formatWeeks(weeks) {
  if (weeks === null || weeks === undefined || weeks === '') return '周次未填写'
  const text = String(weeks).trim()
  if (/^\d+$/.test(text)) return `第${text}周`
  return `第${text.replace(/,/g, '、')}周`
}

export function formatApplicationContent(type, payload) {
  const data = parsePayload(payload)
  if (!data || typeof data !== 'object') return '申请内容格式异常，暂时无法展示'

  switch (String(type || '').toUpperCase()) {
    case 'X': {
      const majors = Array.isArray(data.majors) && data.majors.length > 0
        ? data.majors.join('、')
        : '未填写'
      return `课程名称：${valueOr(data.courseName)}；课程性质：${valueOr(data.natureCode)}；`
        + `学时：${valueOr(data.hours)}；学分：${valueOr(data.credits)}；`
        + `容量：${valueOr(data.capacity)} 人；面向专业：${majors}；开课学期：${valueOr(data.semester)}`
    }
    case 'T': {
      const original = data.original || {}
      const parts = [
        `教学班：${valueOr(data.teachingClassId)}`,
        `原课：${formatWeekday(original.weekday)}${formatPeriods(original.startPeriod)}，${formatWeeks(original.weeks)}`,
      ]
      if (data.replacement) {
        const rep = data.replacement
        parts.push(
          `现课：${formatWeekday(rep.weekday)}${formatPeriods(rep.startPeriod, rep.endPeriod)}，`
          + `${formatWeeks(rep.weeks)}，场地：${valueOr(rep.venueId)}`,
        )
      } else {
        parts.push('现课：纯停课（不安排现课）')
      }
      if (data.reason) parts.push(`理由：${data.reason}`)
      return parts.join('；')
    }
    case 'Y':
      return `场地：${valueOr(data.venueId)}；日期：${valueOr(data.bookDate)}；`
        + `节次：${formatPeriods(data.startPeriod, data.endPeriod)}；用途：${valueOr(data.reason)}`
    case 'C':
      return `撤销场地占用记录 #${valueOr(data.bookingId)}`
    case 'R':
      return `教学班：${valueOr(data.teachingClassId)}；理由：${valueOr(data.reason)}`
    case 'M': {
      const fields = Array.isArray(data.fields) && data.fields.length > 0
        ? data.fields.map((item) => {
            const label = PROFILE_FIELD_LABELS[item?.field] || item?.field || '字段'
            return `${label}改为${valueOr(item?.newValue)}`
          }).join('、')
        : '未填写'
      const reason = data.reason ? `；理由：${data.reason}` : ''
      return `修改内容：${fields}${reason}`
    }
    default:
      return '该类型申请内容暂无中文说明'
  }
}
