package com.fjut.jw.course.internal.application;

import com.fjut.jw.course.internal.domain.CourseStatus;
import com.fjut.jw.course.internal.model.Course;
import com.fjut.jw.course.internal.repository.CourseRepository;
import com.fjut.jw.course.CourseBasicDto;
import com.fjut.jw.course.CourseEnrollmentDto;
import com.fjut.jw.course.OpenCourseDto;
import com.fjut.jw.course.OpenCourseQuery;
import com.fjut.jw.course.internal.web.dto.CourseCreateRequest;
import com.fjut.jw.course.internal.web.dto.CourseDetailDto;
import com.fjut.jw.course.internal.web.dto.CourseListDto;
import com.fjut.jw.course.internal.web.dto.CourseOptionDto;
import com.fjut.jw.course.internal.web.dto.CourseRecountDto;
import com.fjut.jw.course.internal.web.dto.CourseStatusChangeRequest;
import com.fjut.jw.course.internal.web.dto.CourseUpdateRequest;
import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
import com.fjut.jw.shared.common.PageResult;
import com.fjut.jw.shared.ports.EnrollmentStatsPort;
import com.fjut.jw.student.CollegeApi;
import com.fjut.jw.student.CollegeDto;
import com.fjut.jw.student.MajorApi;
import com.fjut.jw.student.MajorDto;
import com.fjut.jw.teacher.TeacherApi;
import com.fjut.jw.teacher.TeacherBasicDto;
import com.fjut.jw.teacher.TeacherOptionDto;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * 课程档案业务(FR-CRS-01/02,角色 C)。
 * "课程编号 + 学期"为业务唯一键,冲突返回 4001;学分 0.5~10、学时正整数不合法返回 4005;
 * 任课教师必须为在职教师,不可用返回 4004(通过 TeacherApi 校验,不直接查询 teacher 表);
 * 课程编号与学期创建后不可修改;课程不物理删除,停用由 C-03 状态机提供。
 * C-10 扩展:courseNo 可选,为空时按 K 规则自动生成(须指定开课学院,课程性质映射性质码);
 * collegeId 可单独指定,majorId 须与学院同时指定并校验归属(9000),齐备时生成教学班号
 * (学期-学院号-专业号-序号);教学班号/学院/专业创建后不可修改;均不指定则保持一期存量形态。
 */
@Service
public class CourseService {

    private static final BigDecimal MIN_CREDITS = new BigDecimal("0.5");
    private static final BigDecimal MAX_CREDITS = new BigDecimal("10");

    private final CourseRepository repository;
    private final TeacherApi teacherApi;
    private final EnrollmentStatsPort enrollmentStatsPort;
    private final CollegeApi collegeApi;
    private final MajorApi majorApi;
    private final CourseCodeService courseCodeService;

    public CourseService(CourseRepository repository, TeacherApi teacherApi,
                         EnrollmentStatsPort enrollmentStatsPort,
                         CollegeApi collegeApi, MajorApi majorApi,
                         CourseCodeService courseCodeService) {
        this.repository = repository;
        this.teacherApi = teacherApi;
        this.enrollmentStatsPort = enrollmentStatsPort;
        this.collegeApi = collegeApi;
        this.majorApi = majorApi;
        this.courseCodeService = courseCodeService;
    }

    /**
     * 新增课程(FR-CRS-01,C-10 扩展):初始状态待开放,selected_count 归零。
     * courseNo 为空时按 K 规则生成(须有开课学院);collegeId 可单独指定(记录开课学院归口,
     * 如公共基础课面向多专业);majorId 须与 collegeId 同时指定,校验存在与归属(9000),
     * 两者齐备时生成教学班号(学期-学院号-专业号-序号);教学班号/学院/专业创建后不可修改。
     */
    @Transactional
    public Long create(CourseCreateRequest request) {
        CollegeDto college = null;
        MajorDto major = null;
        if (request.collegeId() != null) {
            college = requireCollege(request.collegeId());
        }
        if (request.majorId() != null) {
            if (college == null) {
                throw new BusinessException(ErrorCode.PARAM_INVALID,
                        "指定面向专业时须同时指定开课学院");
            }
            major = requireMajor(request.majorId(), request.collegeId());
        }
        String courseNo;
        if (hasText(request.courseNo())) {
            courseNo = request.courseNo().trim();
        } else {
            if (college == null) {
                throw new BusinessException(ErrorCode.PARAM_INVALID,
                        "课程编号为空时须指定开课学院,由 K 规则自动生成课程号");
            }
            courseNo = courseCodeService.nextCourseNo(request.semester(), college.collegeNo(),
                    request.category());
        }
        if (repository.existsByCourseNoAndSemester(courseNo, request.semester())) {
            throw new BusinessException(ErrorCode.COURSE_NO_SEMESTER_EXISTS);
        }
        validateCreditsAndHours(request.credits(), request.hours());
        requireActiveTeacher(request.teacherId());
        Course course = new Course();
        course.setCourseNo(courseNo);
        applyFields(course, request.name(), request.credits(), request.hours(),
                request.category(), request.capacity(), request.teacherId(), request.description());
        course.setSemester(request.semester());
        if (college != null) {
            course.setCollegeId(request.collegeId());
            if (major != null) {
                course.setMajorId(request.majorId());
                course.setTeachingClassNo(courseCodeService.nextTeachingClassNo(request.semester(),
                        college.collegeNo(), major.majorNo()));
            }
        }
        course = repository.save(course);
        return course.getId();
    }

    /**
     * 编辑课程(FR-CRS-01):课程编号与学期不可修改,请求中即使携带也忽略;
     * 容量不得低于已选人数(C-04),低于时返回 4002 并展示当前已选人数;
     * 容量调整留审计,余量由 capacity - selected_count 实时计算。
     */
    @Transactional
    public void update(Long id, CourseUpdateRequest request) {
        Course course = repository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID, "课程不存在"));
        validateCreditsAndHours(request.credits(), request.hours());
        requireActiveTeacher(request.teacherId());
        if (request.capacity() < course.getSelectedCount()) {
            throw new BusinessException(ErrorCode.CAPACITY_BELOW_SELECTED,
                    "容量不得低于已选人数,当前已选 " + course.getSelectedCount() + " 人");
        }
        applyFields(course, request.name(), request.credits(), request.hours(),
                request.category(), request.capacity(), request.teacherId(), request.description());
        repository.save(course);
    }

    /**
     * 重算人数(FR-CRS-03,C-04):selected_count 疑似异常时,管理员从选课模块
     * (EnrollmentStatsPort)重新统计"已选"状态有效人数并写回,留审计;
     * 统计人数超过容量(数据异常)或端口调用失败时返回 4007,不写回。
     */
    @Transactional
    public CourseRecountDto recount(Long id) {
        Course course = repository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID, "课程不存在"));
        long active;
        try {
            active = enrollmentStatsPort.countActiveByCourse(id);
        } catch (Exception ex) {
            throw new BusinessException(ErrorCode.RECOUNT_FAILED, "选课人数重算失败,请稍后重试");
        }
        if (active > course.getCapacity()) {
            throw new BusinessException(ErrorCode.RECOUNT_FAILED,
                    "统计有效选课人数 " + active + " 超过容量 " + course.getCapacity() + ",请检查选课数据");
        }
        course.setSelectedCount((int) active);
        repository.save(course);
        return new CourseRecountDto(String.valueOf(course.getId()), course.getSelectedCount(),
                remainingOf(course));
    }

    /**
     * 课程详情(FR-CRS-02)。
     */
    @Transactional(readOnly = true)
    public CourseDetailDto getDetail(Long id) {
        Course course = repository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID, "课程不存在"));
        TeacherBasicDto teacher = teacherApi.getBasic(course.getTeacherId());
        return new CourseDetailDto(String.valueOf(course.getId()), course.getCourseNo(), course.getName(),
                course.getCredits(), course.getHours(), course.getCategory(), course.getSemester(),
                course.getCapacity(), course.getSelectedCount(), remainingOf(course),
                String.valueOf(course.getTeacherId()), teacher.name(), course.getStatus(),
                course.getDescription(), course.getTeachingClassNo(),
                idToString(course.getCollegeId()), idToString(course.getMajorId()),
                course.getCreatedAt(), course.getUpdatedAt());
    }

    /**
     * 组合分页查询(FR-CRS-02):编号精确、名称模糊、学期/教师/状态精确。
     * 任课教师姓名通过 TeacherApi 组合,不跨模块关联数据表。
     */
    @Transactional(readOnly = true)
    public PageResult<CourseListDto> list(String courseNo, String name, String semester,
                                          Long teacherId, String status, int page, int size) {
        Specification<Course> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (hasText(courseNo)) {
                predicates.add(cb.equal(root.get("courseNo"), courseNo.trim()));
            }
            if (hasText(name)) {
                predicates.add(cb.like(root.get("name"), "%" + name.trim() + "%"));
            }
            if (hasText(semester)) {
                predicates.add(cb.equal(root.get("semester"), semester.trim()));
            }
            if (teacherId != null) {
                predicates.add(cb.equal(root.get("teacherId"), teacherId));
            }
            if (hasText(status)) {
                predicates.add(cb.equal(root.get("status"), status.trim()));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        Page<Course> result = repository.findAll(spec,
                PageRequest.of(Math.max(page, 1) - 1, Math.min(Math.max(size, 1), 100), Sort.by("id")));
        return PageResult.of(result.map(this::toListDto));
    }

    /**
     * 课程状态变更(FR-CRS-03/04,C-03):仅允许按状态机流转,非法流转返回 4003;
     * 重新开放选课要求任课教师在职,否则 4004(教师停用后课程需改派才能重新开放);
     * 开放选课后学生立即可见,由角色 D 的开放课程查询体现。
     */
    @Transactional
    public void changeStatus(Long id, CourseStatusChangeRequest request) {
        CourseStatus target = CourseStatus.fromLabel(request.status());
        if (target == null) {
            throw new BusinessException(ErrorCode.PARAM_INVALID,
                    "课程状态取值须为:待开放/开放选课/已截止/已结课/停用");
        }
        Course course = repository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID, "课程不存在"));
        CourseStatus current = CourseStatus.fromLabel(course.getStatus());
        if (!current.canTransitionTo(target)) {
            throw new BusinessException(ErrorCode.COURSE_STATUS_INVALID,
                    "课程当前状态[" + current.label() + "]不可流转到[" + target.label() + "]");
        }
        if (target == CourseStatus.OPEN) {
            requireActiveTeacher(course.getTeacherId());
        }
        course.setStatus(target.label());
        repository.save(course);
    }

    /**
     * 选课校验用课程信息(C-05):容量、已选人数、余量、状态与学期;
     * 课程不存在时抛业务异常,由调用方(角色 D)事务回滚。
     */
    @Transactional(readOnly = true)
    public CourseEnrollmentDto getForEnrollment(Long courseId) {
        Course course = repository.findById(courseId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID, "课程不存在"));
        return new CourseEnrollmentDto(course.getId(), course.getName(), course.getCredits(),
                course.getSemester(), course.getCapacity(), course.getSelectedCount(),
                remainingOf(course), course.getStatus(), course.getTeacherId());
    }

    /**
     * 开放选课课程分页(C-05):只返回"开放选课"状态,含余量实时计算;
     * keyword 对名称/编号模糊,teacherName 通过在职教师候选按姓名匹配为 teacher_id 集合过滤,
     * 不跨模块关联数据表。
     */
    @Transactional(readOnly = true)
    public PageResult<OpenCourseDto> listOpenCourses(OpenCourseQuery query, int page, int size) {
        Specification<Course> spec = (root, q, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("status"), CourseStatus.OPEN.label()));
            if (hasText(query.keyword())) {
                String keyword = "%" + query.keyword().trim() + "%";
                predicates.add(cb.or(cb.like(root.get("name"), keyword),
                        cb.like(root.get("courseNo"), keyword)));
            }
            if (hasText(query.category())) {
                predicates.add(cb.equal(root.get("category"), query.category().trim()));
            }
            if (hasText(query.semester())) {
                predicates.add(cb.equal(root.get("semester"), query.semester().trim()));
            }
            if (hasText(query.teacherName())) {
                List<Long> teacherIds = teacherApi.listActiveOptions().stream()
                        .filter(option -> option.name().contains(query.teacherName().trim()))
                        .map(TeacherOptionDto::id)
                        .toList();
                if (teacherIds.isEmpty()) {
                    return cb.disjunction();
                }
                predicates.add(root.get("teacherId").in(teacherIds));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        Page<Course> result = repository.findAll(spec,
                PageRequest.of(Math.max(page, 1) - 1, Math.min(Math.max(size, 1), 100), Sort.by("id")));
        return PageResult.of(result.map(this::toOpenDto));
    }

    /**
     * 课程基本信息(C-05):编号、名称、学分、学期与任课教师,供角色 E 成绩与统计使用。
     */
    @Transactional(readOnly = true)
    public CourseBasicDto getBasic(Long courseId) {
        Course course = repository.findById(courseId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID, "课程不存在"));
        TeacherBasicDto teacher = teacherApi.getBasic(course.getTeacherId());
        return new CourseBasicDto(course.getId(), course.getCourseNo(), course.getName(),
                course.getCredits(), course.getSemester(), course.getTeacherId(), teacher.name());
    }

    /**
     * 批量查课程基本信息(二期验收走查加固,角色 D 学分上限校验):不存在的 id 静默跳过
     * (选课记录与课程无外键约束,理论可短暂不一致,不因脏 id 阻断选课);教师姓名逐课补齐,
     * 调用方课程集为学生已选规模,不引入批量教师接口的额外契约。
     */
    @Transactional(readOnly = true)
    public java.util.List<CourseBasicDto> listBasics(java.util.Collection<Long> courseIds) {
        if (courseIds == null || courseIds.isEmpty()) {
            return java.util.List.of();
        }
        java.util.List<CourseBasicDto> result = new java.util.ArrayList<>();
        for (Course course : repository.findAllById(courseIds)) {
            TeacherBasicDto teacher = teacherApi.getBasic(course.getTeacherId());
            result.add(new CourseBasicDto(course.getId(), course.getCourseNo(), course.getName(),
                    course.getCredits(), course.getSemester(), course.getTeacherId(), teacher.name()));
        }
        return result;
    }

    /**
     * 按任课教师查询课程(E-16 走查拍板):teacherId 必填,semester 可选精确过滤,
     * 按课程 id 升序;供角色 E 班级统计的教师所带班级下拉组合。
     */
    @Transactional(readOnly = true)
    public java.util.List<CourseBasicDto> listByTeacher(Long teacherId, String semester) {
        Specification<Course> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("teacherId"), teacherId));
            if (hasText(semester)) {
                predicates.add(cb.equal(root.get("semester"), semester.trim()));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        return repository.findAll(spec, Sort.by("id")).stream()
                .map(course -> {
                    TeacherBasicDto teacher = teacherApi.getBasic(course.getTeacherId());
                    return new CourseBasicDto(course.getId(), course.getCourseNo(), course.getName(),
                            course.getCredits(), course.getSemester(), course.getTeacherId(), teacher.name());
                })
                .toList();
    }

    /**
     * 课程选项(FR-CRS-02,C-06):按学期返回全部状态课程选项(编号、名称、学分),
     * semester 缺省时取当前学期;供管理端与成绩统计选择课程。
     */
    @Transactional(readOnly = true)
    public List<CourseOptionDto> listOptions(String semester) {
        String target = hasText(semester) ? semester.trim() : currentSemester(LocalDate.now(ZoneId.of("Asia/Shanghai")));
        Specification<Course> spec = (root, q, cb) -> cb.equal(root.get("semester"), target);
        return repository.findAll(spec, Sort.by("courseNo")).stream()
                .map(c -> new CourseOptionDto(String.valueOf(c.getId()), c.getCourseNo(),
                        c.getName(), c.getCredits()))
                .toList();
    }

    /**
     * 教师本人任教课程(FR-CRS-02,C-06):只读,按当前登录教师过滤,含容量/已选/余量;
     * 教师可见本人全部状态课程,semester 可选筛选。
     */
    @Transactional(readOnly = true)
    public PageResult<CourseListDto> listByTeacher(Long teacherId, String semester, int page, int size) {
        Specification<Course> spec = (root, q, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("teacherId"), teacherId));
            if (hasText(semester)) {
                predicates.add(cb.equal(root.get("semester"), semester.trim()));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        Page<Course> result = repository.findAll(spec,
                PageRequest.of(Math.max(page, 1) - 1, Math.min(Math.max(size, 1), 100),
                        Sort.by("semester", "id")));
        return PageResult.of(result.map(this::toListDto));
    }

    /**
     * 当前学期口径(C-06):9~12 月为"学年-1";1 月仍属上一学年第一学期;2~8 月为上一学年第二学期。
     * 如学校教务口径不同,仅调整本方法。
     */
    public static String currentSemester(LocalDate date) {
        int year = date.getYear();
        int month = date.getMonthValue();
        if (month >= 9) {
            return year + "-" + (year + 1) + "-1";
        }
        if (month == 1) {
            return (year - 1) + "-" + year + "-1";
        }
        return (year - 1) + "-" + year + "-2";
    }

    private OpenCourseDto toOpenDto(Course course) {
        TeacherBasicDto teacher = teacherApi.getBasic(course.getTeacherId());
        return new OpenCourseDto(course.getId(), course.getCourseNo(), course.getName(),
                course.getCredits(), course.getSemester(), course.getTeacherId(), teacher.name(),
                course.getCategory(), course.getCapacity(), remainingOf(course));
    }

    private void applyFields(Course course, String name, BigDecimal credits, Integer hours,
                             String category, Integer capacity, Long teacherId, String description) {
        course.setName(name);
        course.setCredits(credits);
        course.setHours(hours);
        course.setCategory(category);
        course.setCapacity(capacity);
        course.setTeacherId(teacherId);
        course.setDescription(blankToNull(description));
    }

    private void validateCreditsAndHours(BigDecimal credits, Integer hours) {
        if (credits.compareTo(MIN_CREDITS) < 0 || credits.compareTo(MAX_CREDITS) > 0 || hours <= 0) {
            throw new BusinessException(ErrorCode.CREDITS_OR_HOURS_INVALID,
                    "学分取值 0.5~10 且保留一位小数,学时为正整数");
        }
    }

    private void requireActiveTeacher(Long teacherId) {
        if (!teacherApi.isActive(teacherId)) {
            throw new BusinessException(ErrorCode.TEACHER_UNAVAILABLE, "任课教师不存在或已停用");
        }
    }

    /** 开课学院存在性校验(C-10):经 CollegeApi 读取主数据,不存在返回 9000(无专用错误码) */
    private CollegeDto requireCollege(Long collegeId) {
        return collegeApi.listAll().stream()
                .filter(c -> String.valueOf(collegeId).equals(c.id()))
                .findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID,
                        "开课学院不存在:" + collegeId));
    }

    /** 面向专业存在性与归属校验(C-10):须属于指定学院,违规返回 9000(无专用错误码) */
    private MajorDto requireMajor(Long majorId, Long collegeId) {
        MajorDto major = majorApi.listAll().stream()
                .filter(m -> String.valueOf(majorId).equals(m.id()))
                .findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID,
                        "面向专业不存在:" + majorId));
        if (!String.valueOf(collegeId).equals(major.collegeId())) {
            throw new BusinessException(ErrorCode.PARAM_INVALID,
                    "面向专业与开课学院不匹配,须同属一个学院");
        }
        return major;
    }

    private int remainingOf(Course course) {
        return course.getCapacity() - course.getSelectedCount();
    }

    private CourseListDto toListDto(Course course) {
        TeacherBasicDto teacher = teacherApi.getBasic(course.getTeacherId());
        return new CourseListDto(String.valueOf(course.getId()), course.getCourseNo(), course.getName(),
                course.getCredits(), course.getHours(), course.getCategory(), course.getSemester(),
                course.getCapacity(), course.getSelectedCount(), remainingOf(course),
                String.valueOf(course.getTeacherId()), teacher.name(), course.getStatus(),
                course.getTeachingClassNo(), idToString(course.getCollegeId()),
                idToString(course.getMajorId()));
    }

    /** LA-01 契约:主键 id 以字符串返回,可空列保持 null */
    private String idToString(Long id) {
        return id == null ? null : String.valueOf(id);
    }

    private String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
