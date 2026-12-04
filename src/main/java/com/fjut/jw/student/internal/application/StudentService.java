package com.fjut.jw.student.internal.application;

import com.fjut.jw.shared.account.AccountApi;
import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
import com.fjut.jw.shared.common.PageResult;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.student.internal.model.Student;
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
 */
@Service
public class StudentService {

    private final StudentRepository repository;
    private final AccountApi accountApi;

    public StudentService(StudentRepository repository, AccountApi accountApi) {
        this.repository = repository;
        this.accountApi = accountApi;
    }

    /**
     * 新增学生并创建关联账户(用户名=学号),同一事务。
     */
    @Transactional
    public Long create(StudentCreateRequest request) {
        if (repository.existsByStudentNo(request.studentNo())) {
            throw new BusinessException(ErrorCode.STUDENT_NO_EXISTS);
        }
        Student student = new Student();
        applyFields(student, request.name(), request.gender(), request.className(),
                request.major(), request.gradeYear(), request.phone(), request.email(), request.enrollDate());
        student.setStudentNo(request.studentNo());
        student = repository.save(student);
        // 账户创建失败时随本事务回滚;用户名重复抛 1008
        accountApi.createLinkedAccount(request.studentNo(), Role.STUDENT, student.getId());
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
     * 学籍状态机:在读→休学/退学/毕业;休学→在读/退学;退学、毕业为终态。
     * 如与学校教务规定不一致,以学校规定为准并同步修改校验与测试。
     */
    private boolean canTransit(String from, String to) {
        return switch (from) {
            case "在读" -> "休学".equals(to) || "退学".equals(to) || "毕业".equals(to);
            case "休学" -> "在读".equals(to) || "退学".equals(to);
            default -> false;
        };
    }

    /**
     * 组合分页查询(FR-STU-02):学号精确、姓名模糊、班级/专业/状态精确。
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
                predicates.add(cb.equal(root.get("className"), className.trim()));
            }
            if (hasText(major)) {
                predicates.add(cb.equal(root.get("major"), major.trim()));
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
     */
    @Transactional(readOnly = true)
    public StudentMeDto getMyProfile(Long studentId) {
        Student student = repository.findById(studentId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID, "学生不存在"));
        return new StudentMeDto(String.valueOf(student.getId()), student.getStudentNo(), student.getName(),
                student.getGender(), student.getClassName(), student.getMajor(), student.getGradeYear(),
                student.getPhone(), student.getEmail(), student.getStatus(), student.getEnrollDate());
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
