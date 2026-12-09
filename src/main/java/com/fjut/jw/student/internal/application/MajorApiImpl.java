package com.fjut.jw.student.internal.application;

import com.fjut.jw.student.MajorApi;
import com.fjut.jw.student.MajorDto;
import com.fjut.jw.student.internal.model.College;
import com.fjut.jw.student.internal.model.Major;
import com.fjut.jw.student.internal.repository.CollegeRepository;
import com.fjut.jw.student.internal.repository.MajorRepository;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * MajorApi 实现(B-09):供角色 C 教学班号生成、角色 D 申请等场景读取专业对照。
 * 按编号查询不存在时返回 null,由调用方决定兜底;只返回公开 DTO。
 */
@Service
public class MajorApiImpl implements MajorApi {

    private final MajorRepository repository;
    private final CollegeRepository collegeRepository;

    public MajorApiImpl(MajorRepository repository, CollegeRepository collegeRepository) {
        this.repository = repository;
        this.collegeRepository = collegeRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public List<MajorDto> listAll() {
        return repository.findAll(Sort.by("majorNo")).stream().map(this::toDto).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<MajorDto> listByCollegeNo(String collegeNo) {
        return collegeRepository.findByCollegeNo(collegeNo)
                .map(College::getId)
                .map(collegeId -> repository.findByCollegeId(collegeId).stream()
                        .sorted(java.util.Comparator.comparing(Major::getMajorNo))
                        .map(this::toDto).toList())
                .orElse(List.of());
    }

    @Override
    @Transactional(readOnly = true)
    public MajorDto getByNo(String majorNo) {
        return repository.findByMajorNo(majorNo).map(this::toDto).orElse(null);
    }

    private MajorDto toDto(Major major) {
        College college = collegeRepository.findById(major.getCollegeId()).orElse(null);
        return new MajorDto(String.valueOf(major.getId()), major.getMajorNo(),
                major.getName(), major.getMoeCode(),
                String.valueOf(major.getCollegeId()),
                college == null ? null : college.getCollegeNo(),
                college == null ? null : college.getName());
    }
}
