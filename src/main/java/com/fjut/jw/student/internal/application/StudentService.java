package com.fjut.jw.student.internal.application;

import com.fjut.jw.shared.account.AccountApi;
import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
import com.fjut.jw.shared.common.PageResult;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.student.StudentRosterDto;
import com.fjut.jw.student.internal.model.College;
import com.fjut.jw.student.internal.model.Major;
import com.fjut.jw.student.internal.model.Student;
import com.fjut.jw.student.internal.repository.CollegeRepository;
import com.fjut.jw.student.internal.repository.MajorRepository;
import com.fjut.jw.student.internal.repository.StudentRepository;
import com.fjut.jw.student.internal.web.dto.StudentCreateRequest;
import com.fjut.jw.student.internal.web.dto.StudentListDto;
import com.fjut.jw.student.internal.web.dto.StudentMeDto;
import com.fjut.jw.student.internal.web.dto.StudentUpdateRequest;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * 学生档案业务(FR-STU-01/02,角色 B)。
 * 新增与账户创建在同一事务内:AccountApi 失败则学生记录一并回滚,不产生无账户档案。
 * 学号创建后不可修改;学生不物理删除,处理走 B-03 状态变更。
 * B-10 起支持学院/专业关联落库(编号校验)与在校(在读/延毕)学生名册查询(供角色 C/D)。
 */
@Service
public class StudentService {

    /** 中文班名「专业名+年级级+序班」解析(E-16 走查拍板,档案页班级编码反解析用) */
    private static final java.util.regex.Pattern CLASS_NAME_CN_PATTERN =
            java.util.regex.Pattern.compile("^(.+?)(\\d{4})级(\\d+)班$");

    private final StudentRepository repository;
    private final AccountApi accountApi;
    private final MajorRepository majorRepository;
    private final CollegeRepository collegeRepository;

    public StudentService(StudentRepository repository, AccountApi accountApi,
                          MajorRepository majorRepository, CollegeRepository collegeRepository) {
        this.repository = repository;
        this.accountApi = accountApi;
        this.majorRepository = majorRepository;
        this.collegeRepository = collegeRepository;
    }

    /**
     * 新增学生并创建关联账户(用户名=学号),同一事务。
     */
    @Transactional
    public Long create(StudentCreateRequest request) {
        // 学号二选一路径:显式学号(导入/测试造数兼容)沿用既有口径;不传则按种子规则自动生成(前端新路径)
        String studentNo;
        if (hasText(request.studentNo())) {
            studentNo = request.studentNo().trim();
        } else {
            studentNo = nextStudentNo(request.collegeNo(), request.majorNo(), request.enrollDate());
        }
        if (repository.existsByStudentNo(studentNo)) {
            throw new BusinessException(ErrorCode.STUDENT_NO_EXISTS);
        }
        Student student = new Student();
        applyFields(student, request.name(), request.gender(), request.className(),
                request.major(), request.gradeYear(), request.phone(), request.email(), request.enrollDate());
        student.setStudentNo(studentNo);
        applyMajorAssociation(student, request.collegeNo(), request.majorNo());
        student = repository.save(student);
        // 账户创建失败时随本事务回滚;用户名重复抛 1008
        accountApi.createLinkedAccount(studentNo, Role.STUDENT, student.getId());
        return student.getId();
    }

    /**
     * 编辑学生信息(FR-STU-01):学号不可修改,studentNo 不在更新请求中,即使携带也忽略。
     */
    @Transactional
    public void update(Long id, StudentUpdateRequest request) {
        Student student = repository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID, "学生不存在"));
        applyFields(student, request.name(), request.gender(), request.className(),
                request.major(), request.gradeYear(), request.phone(), request.email(), request.enrollDate());
        applyMajorAssociation(student, request.collegeNo(), request.majorNo());
        repository.save(student);
    }

    /**
     * 学籍状态变更(FR-STU-03,B-03):按状态机流转;
     * 退学/毕业为终态并在同一事务内禁用关联账户;休学不禁用账户,由选课模块按"仅在读可选课"拒绝。
     */
    @Transactional
    public void changeStatus(Long id, String targetStatus, String reason) {
        Student student = repository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID, "学生不存在"));
        if (!canTransit(student.getStatus(), targetStatus)) {
            throw new BusinessException(ErrorCode.STUDENT_STATUS_INVALID,
                    "当前状态[" + student.getStatus() + "]不允许变更为[" + targetStatus + "]");
        }
        student.setStatus(targetStatus);
        repository.save(student);
        if ("退学".equals(targetStatus) || "毕业".equals(targetStatus)) {
            // 同一事务禁用账户;记录不存在时静默返回
            accountApi.disableByRef(Role.STUDENT, id);
        }
    }

    /**
     * 学籍状态机:在读→休学/退学/毕业/延毕;休学→在读/退学;延毕→在读/退学/毕业;退学、毕业为终态。
     * 延毕为 B-10 二期扩展状态(拍板:延毕生保留原学号,状态单独标记);如与学校教务规定不一致,以学校规定为准并同步修改校验与测试。
     */
    private boolean canTransit(String from, String to) {
        return switch (from) {
            case "在读" -> "休学".equals(to) || "退学".equals(to) || "毕业".equals(to) || "延毕".equals(to);
            case "休学" -> "在读".equals(to) || "退学".equals(to);
            case "延毕" -> "在读".equals(to) || "退学".equals(to) || "毕业".equals(to);
            default -> false;
        };
    }

    /**
     * 组合分页查询(FR-STU-02):学号精确;姓名/班级/专业为中文文本,模糊查询(E-16 走查拍板);
     * 状态精确。
     */
    @Transactional(readOnly = true)
    public PageResult<StudentListDto> list(String studentNo, String name, String className,
                                           String major, String status, int page, int size) {
        Specification<Student> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (hasText(studentNo)) {
                predicates.add(cb.equal(root.get("studentNo"), studentNo.trim()));
            }
            if (hasText(name)) {
                predicates.add(cb.like(root.get("name"), "%" + name.trim() + "%"));
            }
            if (hasText(className)) {
                predicates.add(cb.like(root.get("className"), "%" + className.trim() + "%"));
            }
            if (hasText(major)) {
                predicates.add(cb.like(root.get("major"), "%" + major.trim() + "%"));
            }
            if (hasText(status)) {
                predicates.add(cb.equal(root.get("status"), status.trim()));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        Page<Student> result = repository.findAll(spec,
                PageRequest.of(Math.max(page, 1) - 1, Math.min(Math.max(size, 1), 100), Sort.by("id")));
        return PageResult.of(result.map(this::toListDto));
    }

    /**
     * 学生本人档案(B-08):按当前登录账户 refId 定位,只读返回完整联系方式。
     * E-16 走查拍板:班级数据中文化后,额外反解析班级编码(专业号-年级-班序)供档案页并显;
     * 班名不符格式或专业名未命中主数据时编码为 null(前端隐藏)。
     */
    @Transactional(readOnly = true)
    public StudentMeDto getMyProfile(Long studentId) {
        Student student = repository.findById(studentId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID, "学生不存在"));
        return new StudentMeDto(String.valueOf(student.getId()), student.getStudentNo(), student.getName(),
                student.getGender(), student.getClassName(), deriveClassCode(student.getClassName()),
                student.getMajor(), student.getGradeYear(),
                student.getPhone(), student.getEmail(), student.getStatus(), student.getEnrollDate());
    }

    /** 中文班名「专业名+年级级+序班」→ 班级编码「专业号-年级-班序」;不命中时 null */
    private String deriveClassCode(String className) {
        if (className == null) {
            return null;
        }
        java.util.regex.Matcher matcher = CLASS_NAME_CN_PATTERN.matcher(className);
        if (!matcher.matches()) {
            return null;
        }
        return majorRepository.findByName(matcher.group(1)).stream().findFirst()
                .map(major -> major.getMajorNo() + "-" + matcher.group(2) + "-" + matcher.group(3))
                .orElse(null);
    }

    private void applyFields(Student student, String name, String gender, String className,
                             String major, Integer gradeYear, String phone, String email,
                             LocalDate enrollDate) {
        student.setName(name);
        student.setGender(gender);
        student.setClassName(className);
        student.setMajor(major);
        student.setGradeYear(gradeYear);
        student.setPhone(blankToNull(phone));
        student.setEmail(blankToNull(email));
        student.setEnrollDate(enrollDate);
    }

    /**
     * 学院/专业关联落库(B-10 新数据强制关联):两编号同给或同缺,缺省不建立/不改动关联(存量回填兜底);
     * 专业号不存在 2015、学院号不存在 2016、学院号与专业号不匹配 2017、专业文本与专业号不一致 9000。
     * 关联成功后专业文本同步为专业主数据名称,保持展示口径与关联一致。
     */
    private void applyMajorAssociation(Student student, String collegeNo, String majorNo) {
        boolean hasCollege = hasText(collegeNo);
        boolean hasMajor = hasText(majorNo);
        if (!hasCollege && !hasMajor) {
            return;
        }
        if (hasCollege != hasMajor) {
            throw new BusinessException(ErrorCode.PARAM_INVALID, "学院号与专业号须同时提供");
        }
        Major major = majorRepository.findByMajorNo(majorNo.trim())
                .orElseThrow(() -> new BusinessException(ErrorCode.STUDENT_MAJOR_NOT_EXISTS));
        College college = collegeRepository.findByCollegeNo(collegeNo.trim())
                .orElseThrow(() -> new BusinessException(ErrorCode.STUDENT_COLLEGE_NOT_EXISTS));
        if (!major.getCollegeId().equals(college.getId())) {
            throw new BusinessException(ErrorCode.STUDENT_COLLEGE_MAJOR_MISMATCH);
        }
        if (!student.getMajor().equals(major.getName())) {
            throw new BusinessException(ErrorCode.PARAM_INVALID,
                    "专业与专业号不一致,应为[" + major.getName() + "]");
        }
        student.setCollegeId(college.getId());
        student.setMajorId(major.getId());
    }

    /**
     * 学号生成种子:S+学院号(2位)+专业号(4位)+入学年份(4位)+流水(3位),共 14 位,与教师工号统一同构;
     * 流水按同前缀从 001 递增(学生不物理删除,前缀计数即最大流水号),超 999 报错;
     * 自动生成路径 collegeNo/majorNo 必填,且专业号前 2 位须与学院号一致(B-09 专业号=学院号+院内序号);
     * 并发竞态由 uk_student_no 唯一键兜底。
     */
    private String nextStudentNo(String collegeNo, String majorNo, LocalDate enrollDate) {
        if (!hasText(collegeNo) || !hasText(majorNo)) {
            throw new BusinessException(ErrorCode.PARAM_INVALID, "自动生成学号时必须选择所属学院与专业");
        }
        String college = collegeNo.trim();
        String major = majorNo.trim();
        if (!college.matches("\\d{2}") || !major.matches("\\d{4}") || !major.startsWith(college)) {
            throw new BusinessException(ErrorCode.PARAM_INVALID,
                    "学院号(2位)与专业号(4位)不匹配,专业号前两位应为学院号");
        }
        String prefix = "S" + college + major + String.format("%04d", enrollDate.getYear());
        long seq = repository.countByStudentNoStartingWith(prefix) + 1;
        if (seq > 999) {
            throw new BusinessException(ErrorCode.PARAM_INVALID,
                    "学号流水号超出 3 位上限:" + prefix);
        }
        return prefix + String.format("%03d", seq);
    }

    /**
     * 在校(在读/延毕)学生名册查询(B-10 扩展 StudentApi,班级课表与点名册用,角色 C/D):
     * 班级/专业号/年级三个条件均可选,但至少提供一个,全空抛 9000;专业号不存在抛 2015;按学号升序。
     */
    @Transactional(readOnly = true)
    public List<StudentRosterDto> listStudents(String className, String majorNo, Integer gradeYear) {
        if (!hasText(className) && !hasText(majorNo) && gradeYear == null) {
            throw new BusinessException(ErrorCode.PARAM_INVALID, "至少提供一个查询条件(班级/专业号/年级)");
        }
        Long majorId = null;
        if (hasText(majorNo)) {
            majorId = majorRepository.findByMajorNo(majorNo.trim())
                    .orElseThrow(() -> new BusinessException(ErrorCode.STUDENT_MAJOR_NOT_EXISTS)).getId();
        }
        final Long filterMajorId = majorId;
        final String filterClassName = hasText(className) ? className.trim() : null;
        Specification<Student> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(root.get("status").in("在读", "延毕"));
            if (filterClassName != null) {
                predicates.add(cb.equal(root.get("className"), filterClassName));
            }
            if (filterMajorId != null) {
                predicates.add(cb.equal(root.get("majorId"), filterMajorId));
            }
            if (gradeYear != null) {
                predicates.add(cb.equal(root.get("gradeYear"), gradeYear));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        return repository.findAll(spec, Sort.by("studentNo")).stream()
                .map(s -> new StudentRosterDto(String.valueOf(s.getId()), s.getStudentNo(), s.getName(),
                        s.getClassName(), s.getMajor(), s.getGradeYear()))
                .toList();
    }

    private StudentListDto toListDto(Student student) {
        return new StudentListDto(String.valueOf(student.getId()), student.getStudentNo(), student.getName(),
                student.getGender(), student.getClassName(), student.getMajor(), student.getGradeYear(),
                maskPhone(student.getPhone()), maskEmail(student.getEmail()),
                student.getStatus(), student.getEnrollDate());
    }

    /**
     * 手机号脱敏(LB-03 基础口径):保留前 3 后 4,如 138****1234。
     */
    private String maskPhone(String phone) {
        if (phone == null || phone.length() < 7) {
            return phone;
        }
        return phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4);
    }

    /**
     * 邮箱脱敏:保留首字符与 @ 后域名,如 z***@example.com。
     */
    private String maskEmail(String email) {
        if (email == null || !email.contains("@") || email.indexOf('@') == 0) {
            return email;
        }
        int at = email.indexOf('@');
        return email.charAt(0) + "***" + email.substring(at);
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
