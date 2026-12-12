// 学期口径统一工具(L6 审查修复):CourseForm/CourseList 共用,避免手输与下拉口径不一。
// 口径:9~12 月为"学年-1";1 月仍属上一学年第一学期;2~8 月为上一学年第二学期。

export function currentSemester(date = new Date()) {
  const year = date.getFullYear()
  const month = date.getMonth() + 1
  if (month >= 9) return `${year}-${year + 1}-1`
  if (month === 1) return `${year - 1}-${year}-1`
  return `${year - 1}-${year}-2`
}

// 以当前学期为中心前后各 2 学年的学期下拉选项;去掉晚于当前学期的选项——
// 未来学期主数据未经维护时选中会触发 4012"学期主数据缺失"(C-11 fail-closed),直接不给选项。
export function semesterOptions() {
  const cur = currentSemester()
  const startYear = Number(cur.split('-')[0])
  const list = []
  for (let y = startYear - 2; y <= startYear + 2; y++) {
    list.push(`${y}-${y + 1}-1`, `${y}-${y + 1}-2`)
  }
  return list
    .filter((s) => s <= cur)
    .map((s) => ({ value: s, label: s }))
}
