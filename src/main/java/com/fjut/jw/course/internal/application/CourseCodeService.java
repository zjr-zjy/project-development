package com.fjut.jw.course.internal.application;

import com.fjut.jw.course.internal.repository.CourseRepository;
import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * 课程编号与教学班号生成规则(FR-A2-C03/C04,C-10)。
 * 教学班号 = 学期-学院号-专业号-教学班序号,如 2026-2027-1-01-0101-2;
 * 末段序号按同学期同专业跨课程递增(课程不物理删除,前缀计数即最大序号),不补零;
 * 课程号 K 规则(新开课,一期存量不变) = K + 开课学院号(2 位) + 性质码(1 位) + 流水号(3 位),共 7 位;
 * 性质码:必修 A/限选 B/任选 X/实验 S/公共基础 G;公共课归口:数学/物理→01、英语→03、经济公选→02;
 * K 流水号按同学期同学院同性质码重计(课程号唯一键含学期,跨学期可复用),超 999 返回 9000;
 * 并发竞态由唯一键兜底:uk_course_teaching_class_no 与 uk_course_no_semester。
 */
@Service
public class CourseCodeService {

    /** 课程性质文本 → 性质码(任务书 3 关键设计约定) */
    private static final Map<String, String> NATURE_CODES = Map.of(
            "必修", "A",
            "限选", "B",
            "任选", "X",
            "实验", "S",
            "公共基础", "G");

    /** K 课程号流水号上限,3 位 */
    private static final long MAX_SERIAL = 999;

    private final CourseRepository courseRepository;

    public CourseCodeService(CourseRepository courseRepository) {
        this.courseRepository = courseRepository;
    }

    /**
     * 生成下一个教学班号(C-10):学期-学院号-专业号-序号,序号同学期同专业跨课程递增,不补零。
     */
    public String nextTeachingClassNo(String semester, String collegeNo, String majorNo) {
        String prefix = semester + "-" + collegeNo + "-" + majorNo + "-";
        long seq = courseRepository.countByTeachingClassNoStartingWith(prefix) + 1;
        return prefix + seq;
    }

    /**
     * 按 K 规则生成新开课课程号(C-10):K+学院号(2 位)+性质码(1 位)+流水号(3 位);
     * 流水号同学期同学院同性质码内递增,超 999 返回 9000;性质文本不在映射内返回 9000。
     */
    public String nextCourseNo(String semester, String collegeNo, String category) {
        String nature = NATURE_CODES.get(category == null ? null : category.trim());
        if (nature == null) {
            throw new BusinessException(ErrorCode.PARAM_INVALID,
                    "自动生成课程号时,课程性质须为 必修/限选/任选/实验/公共基础 之一:" + category);
        }
        String prefix = "K" + collegeNo + nature;
        long seq = courseRepository.countByCourseNoPrefixAndSemester(prefix, semester) + 1;
        if (seq > MAX_SERIAL) {
            throw new BusinessException(ErrorCode.PARAM_INVALID,
                    "K 规则流水号超出 3 位上限:" + prefix);
        }
        return prefix + String.format("%03d", seq);
    }
}
