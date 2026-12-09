package com.fjut.jw.student.internal.application;

import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
import com.fjut.jw.shared.common.PageResult;
import com.fjut.jw.student.internal.model.College;
import com.fjut.jw.student.internal.model.Major;
import com.fjut.jw.student.internal.repository.CollegeRepository;
import com.fjut.jw.student.internal.repository.MajorRepository;
import com.fjut.jw.student.internal.web.dto.MajorCreateRequest;
import com.fjut.jw.student.internal.web.dto.MajorListDto;
import com.fjut.jw.student.internal.web.dto.MajorUpdateRequest;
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
 * 专业主数据业务(B-09)。专业号创建后不可修改(更新请求不含编号字段);
 * 专业号前两位必须与所属学院号一致;moe_code 全表唯一对照一个专业。
 */
@Service
public class MajorService {

    private final MajorRepository repository;
    private final CollegeRepository collegeRepository;

    public MajorService(MajorRepository repository, CollegeRepository collegeRepository) {
        this.repository = repository;
        this.collegeRepository = collegeRepository;
    }

    @Transactional
    public Long create(MajorCreateRequest request) {
        College college = collegeRepository.findById(request.collegeId())
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID, "所属学院不存在"));
        if (repository.existsByMajorNo(request.majorNo())) {
            throw new BusinessException(ErrorCode.MAJOR_NO_EXISTS);
        }
        if (!request.majorNo().startsWith(college.getCollegeNo())) {
            throw new BusinessException(ErrorCode.MAJOR_NO_INVALID,
                    "专业号[" + request.majorNo() + "]须以所属学院号[" + college.getCollegeNo() + "]开头");
        }
        if (repository.existsByMoeCode(request.moeCode())) {
            throw new BusinessException(ErrorCode.MOE_CODE_EXISTS);
        }
        Major major = new Major();
        major.setMajorNo(request.majorNo());
        major.setName(request.name().trim());
        major.setMoeCode(request.moeCode());
        major.setCollegeId(college.getId());
        return repository.save(major).getId();
    }

    /**
     * 编辑专业名称与教育部代码;专业号与所属学院不可修改。
     */
    @Transactional
    public void update(Long id, MajorUpdateRequest request) {
        Major major = repository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID, "专业不存在"));
        repository.findByMoeCode(request.moeCode())
                .filter(m -> !m.getId().equals(id))
                .ifPresent(m -> {
                    throw new BusinessException(ErrorCode.MOE_CODE_EXISTS);
                });
        major.setName(request.name().trim());
        major.setMoeCode(request.moeCode());
        repository.save(major);
    }

    @Transactional
    public void delete(Long id) {
        Major major = repository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID, "专业不存在"));
        repository.delete(major);
    }

    /**
     * 组合分页查询:专业号精确、名称模糊、学院号精确(先解析学院);按专业号升序。
     */
    @Transactional(readOnly = true)
    public PageResult<MajorListDto> list(String majorNo, String name, String collegeNo,
                                         int page, int size) {
        Long collegeId = null;
        if (hasText(collegeNo)) {
            collegeId = collegeRepository.findByCollegeNo(collegeNo.trim())
                    .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID, "学院不存在"))
                    .getId();
        }
        final Long filterCollegeId = collegeId;
        Specification<Major> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (hasText(majorNo)) {
                predicates.add(cb.equal(root.get("majorNo"), majorNo.trim()));
            }
            if (hasText(name)) {
                predicates.add(cb.like(root.get("name"), "%" + name.trim() + "%"));
            }
            if (filterCollegeId != null) {
                predicates.add(cb.equal(root.get("collegeId"), filterCollegeId));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        Page<Major> result = repository.findAll(spec,
                PageRequest.of(Math.max(page, 1) - 1, Math.min(Math.max(size, 1), 100),
                        Sort.by("majorNo")));
        return PageResult.of(result.map(this::toListDto));
    }

    @Transactional(readOnly = true)
    public MajorListDto get(Long id) {
        return repository.findById(id).map(this::toListDto)
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID, "专业不存在"));
    }

    private MajorListDto toListDto(Major major) {
        College college = collegeRepository.findById(major.getCollegeId()).orElse(null);
        return new MajorListDto(String.valueOf(major.getId()), major.getMajorNo(),
                major.getName(), major.getMoeCode(),
                String.valueOf(major.getCollegeId()),
                college == null ? null : college.getCollegeNo(),
                college == null ? null : college.getName());
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
