package com.fjut.jw.teacher.internal.application;

import com.fjut.jw.shared.account.AccountApi;
import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
import com.fjut.jw.shared.common.PageResult;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.teacher.internal.model.Teacher;
import com.fjut.jw.teacher.internal.repository.TeacherRepository;
import com.fjut.jw.teacher.internal.web.dto.TeacherCreateRequest;
import com.fjut.jw.teacher.internal.web.dto.TeacherListDto;
import com.fjut.jw.teacher.internal.web.dto.TeacherUpdateRequest;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * 教师档案业务(FR-TEA-01/02,角色 B)。
 * 新增与账户创建在同一事务内:AccountApi 失败则教师记录一并回滚,不产生无账户档案。
 * 工号创建后不可修改;教师不物理删除,停用处理在 B-06 提供。
 */
@Service
public class TeacherService {

    private final TeacherRepository repository;
    private final AccountApi accountApi;

    public TeacherService(TeacherRepository repository, AccountApi accountApi) {
        this.repository = repository;
        this.accountApi = accountApi;
    }

    /**
     * 新增教师并创建关联账户(用户名=工号),同一事务。
     */
    @Transactional
    public Long create(TeacherCreateRequest request) {
        if (repository.existsByTeacherNo(request.teacherNo())) {
            throw new BusinessException(ErrorCode.TEACHER_NO_EXISTS);
        }
        Teacher teacher = new Teacher();
        applyFields(teacher, request.name(), request.gender(), request.title(),
                request.department(), request.qualification(), request.phone(), request.email());
        teacher.setTeacherNo(request.teacherNo());
        teacher = repository.save(teacher);
        // 账户创建失败时随本事务回滚;用户名重复抛 1008
        accountApi.createLinkedAccount(request.teacherNo(), Role.TEACHER, teacher.getId());
        return teacher.getId();
    }

    /**
     * 编辑教师信息(FR-TEA-01):工号不可修改,teacherNo 不在更新请求中,即使携带也忽略。
     */
    @Transactional
    public void update(Long id, TeacherUpdateRequest request) {
        Teacher teacher = repository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID, "教师不存在"));
        applyFields(teacher, request.name(), request.gender(), request.title(),
                request.department(), request.qualification(), request.phone(), request.email());
        repository.save(teacher);
    }

    /**
     * 组合分页查询(FR-TEA-02):工号精确、姓名模糊、院系/职称/状态精确。
     */
    @Transactional(readOnly = true)
    public PageResult<TeacherListDto> list(String teacherNo, String name, String department,
                                           String title, String status, int page, int size) {
        Specification<Teacher> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (hasText(teacherNo)) {
                predicates.add(cb.equal(root.get("teacherNo"), teacherNo.trim()));
            }
            if (hasText(name)) {
                predicates.add(cb.like(root.get("name"), "%" + name.trim() + "%"));
            }
            if (hasText(department)) {
                predicates.add(cb.equal(root.get("department"), department.trim()));
            }
            if (hasText(title)) {
                predicates.add(cb.equal(root.get("title"), title.trim()));
            }
            if (hasText(status)) {
                predicates.add(cb.equal(root.get("status"), status.trim()));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        Page<Teacher> result = repository.findAll(spec,
                PageRequest.of(Math.max(page, 1) - 1, Math.min(Math.max(size, 1), 100), Sort.by("id")));
        return PageResult.of(result.map(this::toListDto));
    }

    private void applyFields(Teacher teacher, String name, String gender, String title,
                             String department, String qualification, String phone, String email) {
        teacher.setName(name);
        teacher.setGender(gender);
        teacher.setTitle(blankToNull(title));
        teacher.setDepartment(department);
        teacher.setQualification(blankToNull(qualification));
        teacher.setPhone(blankToNull(phone));
        teacher.setEmail(blankToNull(email));
    }

    private TeacherListDto toListDto(Teacher teacher) {
        return new TeacherListDto(String.valueOf(teacher.getId()), teacher.getTeacherNo(), teacher.getName(),
                teacher.getGender(), teacher.getTitle(), teacher.getDepartment(), teacher.getQualification(),
                maskPhone(teacher.getPhone()), maskEmail(teacher.getEmail()), teacher.getStatus());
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
