package com.fjut.jw.teacher.internal.application;

import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
import com.fjut.jw.teacher.ProfilePort;
import com.fjut.jw.teacher.internal.model.Teacher;
import com.fjut.jw.teacher.internal.repository.TeacherRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * ProfilePort 实现(D-11):个人信息修改申请通过后按白名单更新教师档案。
 * 白名单仅含教师本人可自改字段(联系方式/职称/任教资格),与姓名、工号、学院归属、
 * 在职状态等敏感字段隔离(后者仅管理员通道可变更);各字段长度与 teacher 表列宽一致,
 * 超长返回 9000,申请流程随异常回滚;不落 @Audited(审计在申请模块的审批动作上)。
 */
@Component
public class ProfilePortImpl implements ProfilePort {

    /** 可经 M 类申请变更的白名单字段 → teacher 表列宽上限 */
    private static final Map<String, Integer> ALLOWED_FIELDS = Map.of(
            "phone", 20,
            "email", 100,
            "title", 50,
            "qualification", 200);

    private final TeacherRepository teacherRepository;

    public ProfilePortImpl(TeacherRepository teacherRepository) {
        this.teacherRepository = teacherRepository;
    }

    @Override
    @Transactional
    public int updateProfile(Long teacherId, List<ProfileFieldChange> changes) {
        Teacher teacher = teacherRepository.findById(teacherId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID,
                        "教师不存在:" + teacherId));
        for (ProfileFieldChange change : changes) {
            Integer maxLength = ALLOWED_FIELDS.get(change.field());
            if (maxLength == null) {
                throw new BusinessException(ErrorCode.PARAM_INVALID,
                        "不允许经申请变更的字段: " + change.field());
            }
            if (change.newValue() != null && change.newValue().length() > maxLength) {
                throw new BusinessException(ErrorCode.PARAM_INVALID,
                        "字段 " + change.field() + " 超过 " + maxLength + " 字上限");
            }
            applyField(teacher, change.field(), change.newValue());
        }
        teacherRepository.save(teacher);
        return changes.size();
    }

    private void applyField(Teacher teacher, String field, String value) {
        Set<String> fieldNames = ALLOWED_FIELDS.keySet();
        if (!fieldNames.contains(field)) {
            throw new BusinessException(ErrorCode.PARAM_INVALID, "未知字段: " + field);
        }
        switch (field) {
            case "phone" -> teacher.setPhone(value);
            case "email" -> teacher.setEmail(value);
            case "title" -> teacher.setTitle(value);
            case "qualification" -> teacher.setQualification(value);
            default -> throw new BusinessException(ErrorCode.PARAM_INVALID, "未知字段: " + field);
        }
    }
}
