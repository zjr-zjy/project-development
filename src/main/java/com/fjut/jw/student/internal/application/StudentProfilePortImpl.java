package com.fjut.jw.student.internal.application;

import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
import com.fjut.jw.student.StudentProfilePort;
import com.fjut.jw.student.internal.model.Student;
import com.fjut.jw.student.internal.repository.StudentRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * StudentProfilePort 实现:学生 M 类申请通过后按白名单更新学生档案。
 * 与教师 ProfilePortImpl 对称:学生白名单仅联系方式(phone/email),
 * 列宽与 student 表一致(V2001),超长 9000 申请流程回滚;不落 @Audited(审计在审批动作上)。
 */
@Component
public class StudentProfilePortImpl implements StudentProfilePort {

    /** 学生可经 M 类申请变更的白名单字段 → student 表列宽上限(V2001) */
    private static final Map<String, Integer> ALLOWED_FIELDS = Map.of(
            "phone", 20,
            "email", 100);

    private final StudentRepository studentRepository;

    public StudentProfilePortImpl(StudentRepository studentRepository) {
        this.studentRepository = studentRepository;
    }

    @Override
    @Transactional
    public int updateProfile(Long studentId, List<StudentFieldChange> changes) {
        Student student = studentRepository.findById(studentId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID,
                        "学生不存在:" + studentId));
        for (StudentFieldChange change : changes) {
            Integer maxLength = ALLOWED_FIELDS.get(change.field());
            if (maxLength == null) {
                throw new BusinessException(ErrorCode.PARAM_INVALID,
                        "学生不允许经申请变更的字段: " + change.field());
            }
            if (change.newValue() != null && change.newValue().length() > maxLength) {
                throw new BusinessException(ErrorCode.PARAM_INVALID,
                        "字段 " + change.field() + " 超过 " + maxLength + " 字上限");
            }
            switch (change.field()) {
                case "phone" -> student.setPhone(change.newValue());
                case "email" -> student.setEmail(change.newValue());
                default -> throw new BusinessException(ErrorCode.PARAM_INVALID,
                        "未知字段: " + change.field());
            }
        }
        studentRepository.save(student);
        return changes.size();
    }

    /** 供校验对齐:学生侧白名单字段名 */
    public static Set<String> allowedFields() {
        return ALLOWED_FIELDS.keySet();
    }
}
