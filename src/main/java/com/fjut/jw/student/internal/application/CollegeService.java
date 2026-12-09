package com.fjut.jw.student.internal.application;

import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
import com.fjut.jw.shared.common.PageResult;
import com.fjut.jw.student.internal.model.College;
import com.fjut.jw.student.internal.repository.CollegeRepository;
import com.fjut.jw.student.internal.repository.MajorRepository;
import com.fjut.jw.student.internal.web.dto.CollegeCreateRequest;
import com.fjut.jw.student.internal.web.dto.CollegeListDto;
import com.fjut.jw.student.internal.web.dto.CollegeUpdateRequest;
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
 * 学院主数据业务(B-09)。学院号创建后不可修改(更新请求不含编号字段);
 * 00 校级教务处哨兵行与被专业引用的学院不可删除。
 */
@Service
public class CollegeService {

    private final CollegeRepository repository;
    private final MajorRepository majorRepository;

    public CollegeService(CollegeRepository repository, MajorRepository majorRepository) {
        this.repository = repository;
        this.majorRepository = majorRepository;
    }

    @Transactional
    public Long create(CollegeCreateRequest request) {
        if (repository.existsByCollegeNo(request.collegeNo())) {
            throw new BusinessException(ErrorCode.COLLEGE_NO_EXISTS);
        }
        College college = new College();
        college.setCollegeNo(request.collegeNo());
        college.setName(request.name().trim());
        college.setType(request.type() == null ? "学院" : request.type());
        return repository.save(college).getId();
    }

    /**
     * 编辑学院名称;编号与类型不可修改。
     */
    @Transactional
    public void update(Long id, CollegeUpdateRequest request) {
        College college = repository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID, "学院不存在"));
        college.setName(request.name().trim());
        repository.save(college);
    }

    /**
     * 删除学院:00 哨兵行与被专业引用的学院拒绝(2008)。
     */
    @Transactional
    public void delete(Long id) {
        College college = repository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID, "学院不存在"));
        if ("00".equals(college.getCollegeNo()) || majorRepository.countByCollegeId(id) > 0) {
            throw new BusinessException(ErrorCode.COLLEGE_DELETE_DENIED);
        }
        repository.delete(college);
    }

    /**
     * 组合分页查询:学院号精确、名称模糊;按学院号升序。
     */
    @Transactional(readOnly = true)
    public PageResult<CollegeListDto> list(String collegeNo, String name, int page, int size) {
        Specification<College> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (hasText(collegeNo)) {
                predicates.add(cb.equal(root.get("collegeNo"), collegeNo.trim()));
            }
            if (hasText(name)) {
                predicates.add(cb.like(root.get("name"), "%" + name.trim() + "%"));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        Page<College> result = repository.findAll(spec,
                PageRequest.of(Math.max(page, 1) - 1, Math.min(Math.max(size, 1), 100),
                        Sort.by("collegeNo")));
        return PageResult.of(result.map(this::toListDto));
    }

    @Transactional(readOnly = true)
    public CollegeListDto get(Long id) {
        return repository.findById(id).map(this::toListDto)
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID, "学院不存在"));
    }

    private CollegeListDto toListDto(College college) {
        return new CollegeListDto(String.valueOf(college.getId()), college.getCollegeNo(),
                college.getName(), college.getType());
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
