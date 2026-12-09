package com.fjut.jw.teacher.internal.application;

import com.fjut.jw.shared.account.AccountApi;
import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
import com.fjut.jw.shared.common.PageResult;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.teacher.TeacherApi;
import com.fjut.jw.teacher.TeacherBasicDto;
import com.fjut.jw.teacher.TeacherOptionDto;
import com.fjut.jw.teacher.internal.model.Teacher;
import com.fjut.jw.teacher.internal.repository.TeacherRepository;
import com.fjut.jw.teacher.internal.web.dto.TeacherCreateRequest;
import com.fjut.jw.teacher.internal.web.dto.TeacherListDto;
import com.fjut.jw.teacher.internal.web.dto.TeacherMeDto;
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

    /**
     * 教师停用/恢复(B-06):停用后不出现在任课候选列表;历史课程、选课与成绩记录保留;
     * 重复停用/恢复返回 3003;恢复(停用→在职)始终允许。
     */
    @Transactional
    public void changeStatus(Long id, String targetStatus) {
        Teacher teacher = repository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID, "教师不存在"));
        if (teacher.getStatus().equals(targetStatus)) {
            throw new BusinessException(ErrorCode.TEACHER_SUSPENDED,
                    "在职".equals(targetStatus) ? "教师已是在职状态" : "教师已停用,恢复后方可任课");
        }
        teacher.setStatus(targetStatus);
        repository.save(teacher);
    }

    /**
     * 任教资格维护(FR-TEA-03,B-06):文本说明,≤200 字。
     */
    @Transactional
    public void updateQualification(Long id, String qualification) {
        Teacher teacher = repository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID, "教师不存在"));
        teacher.setQualification(qualification);
        repository.save(teacher);
    }

    /**
     * 在职教师候选项(B-06):供课程设置任课教师,按院系、姓名排序;department 可选筛选。
     * 返回契约 DTO:仅 id/teacherNo/name/department,不含联系方式。
     */
    @Transactional(readOnly = true)
    public List<TeacherOptionDto> listActiveOptions(String department) {
        Specification<Teacher> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("status"), "在职"));
            if (hasText(department)) {
                predicates.add(cb.equal(root.get("department"), department.trim()));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        return repository.findAll(spec, Sort.by("department", "name")).stream()
                .map(t -> new TeacherOptionDto(t.getId(), t.getTeacherNo(), t.getName(), t.getDepartment()))
                .toList();
    }

    /**
     * 按工号查在职教师(C-12 扩展,教师课表身份映射):不存在或已停用返回 null,不抛异常。
     */
    @Transactional(readOnly = true)
    public TeacherOptionDto getByTeacherNo(String teacherNo) {
        if (!hasText(teacherNo)) {
            return null;
        }
        return repository.findAll().stream()
                .filter(t -> teacherNo.equals(t.getTeacherNo()) && "在职".equals(t.getStatus()))
                .findFirst()
                .map(t -> new TeacherOptionDto(t.getId(), t.getTeacherNo(), t.getName(), t.getDepartment()))
                .orElse(null);
    }

    /**
     * 教师是否可用于任课(B-06):存在且在职;课程保存与开放选课前校验。
     */
    @Transactional(readOnly = true)
    public boolean isActive(Long teacherId) {
        return repository.findById(teacherId)
                .map(t -> "在职".equals(t.getStatus()))
                .orElse(false);
    }

    /**
     * 教师基本信息(B-06):工号、姓名、院系,供课程与成绩展示。
     */
    @Transactional(readOnly = true)
    public TeacherBasicDto getBasic(Long teacherId) {
        return repository.findById(teacherId)
                .map(t -> new TeacherBasicDto(t.getTeacherNo(), t.getName(), t.getDepartment()))
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID, "教师不存在"));
    }

    /**
     * 教师本人档案(B-08):按当前登录账户 refId 定位,只读返回完整联系方式。
     */
    @Transactional(readOnly = true)
    public TeacherMeDto getMyProfile(Long teacherId) {
        Teacher teacher = repository.findById(teacherId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID, "教师不存在"));
        return new TeacherMeDto(String.valueOf(teacher.getId()), teacher.getTeacherNo(), teacher.getName(),
                teacher.getGender(), teacher.getTitle(), teacher.getDepartment(), teacher.getQualification(),
                teacher.getPhone(), teacher.getEmail(), teacher.getStatus());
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
