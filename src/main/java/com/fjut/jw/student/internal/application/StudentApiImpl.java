package com.fjut.jw.student.internal.application;

import com.fjut.jw.student.StudentApi;
import com.fjut.jw.student.StudentBasicDto;
import com.fjut.jw.student.StudentStatusDto;
import com.fjut.jw.student.internal.model.Student;
import com.fjut.jw.student.internal.repository.StudentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/**
 * StudentApi 实现(B-08 补齐):供角色 D/E 查询学籍状态与基本信息。
 * 学生不存在时 getStatus 返回 exists=false 不抛异常;只返回公开 DTO。
 */
@Service
public class StudentApiImpl implements StudentApi {

    private final StudentRepository repository;

    public StudentApiImpl(StudentRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional(readOnly = true)
    public StudentStatusDto getStatus(Long studentId) {
        Optional<Student> student = repository.findById(studentId);
        return student.map(s -> new StudentStatusDto(true, s.getStatus()))
                .orElseGet(() -> new StudentStatusDto(false, null));
    }

    @Override
    @Transactional(readOnly = true)
    public StudentBasicDto getBasic(Long studentId) {
        return repository.findById(studentId)
                .map(s -> new StudentBasicDto(s.getStudentNo(), s.getName(), s.getClassName(), s.getMajor()))
                .orElseThrow(() -> new com.fjut.jw.shared.common.BusinessException(
                        com.fjut.jw.shared.common.ErrorCode.PARAM_INVALID, "学生不存在"));
    }

    @Override
    @Transactional(readOnly = true)
    public boolean exists(Long studentId) {
        return repository.existsById(studentId);
    }
}
