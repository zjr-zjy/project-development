package com.fjut.jw.course.internal.web.dto;

/**
 * 单节次时间映射(C-09):no 为节次号 1~10 连续递增,startTime/endTime 为 HH:mm,
 * 结束须晚于开始,相邻节次不得重叠(允许空隙,如午休)。
 * 拍板口径:每天 10 节 = 默认 5 大节 x 2 小节,大节为相邻两节的概念分组,不在数据中显式建模。
 */
public record SectionTimeDto(Integer no, String startTime, String endTime) {
}
