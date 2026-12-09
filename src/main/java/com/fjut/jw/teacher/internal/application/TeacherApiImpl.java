package com.fjut.jw.teacher.internal.application;

import com.fjut.jw.teacher.TeacherApi;
import com.fjut.jw.teacher.TeacherBasicDto;
import com.fjut.jw.teacher.TeacherOptionDto;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * TeacherApi 实现(B-06):供角色 C 查询教师候选与状态。
 * 只返回公开 DTO;停用教师不出现在候选列表,isActive 校验存在且在职。
 */
@Service
public class TeacherApiImpl implements TeacherApi {

    private final TeacherService teacherService;

    public TeacherApiImpl(TeacherService teacherService) {
        this.teacherService = teacherService;
    }

    @Override
    public List<TeacherOptionDto> listActiveOptions() {
        // 无院系筛选,返回全部在职教师
        return teacherService.listActiveOptions(null);
    }

    @Override
    public TeacherBasicDto getBasic(Long teacherId) {
        return teacherService.getBasic(teacherId);
    }

    @Override
    public boolean isActive(Long teacherId) {
        return teacherService.isActive(teacherId);
    }

    @Override
    public TeacherOptionDto getByTeacherNo(String teacherNo) {
        return teacherService.getByTeacherNo(teacherNo);
    }
}
