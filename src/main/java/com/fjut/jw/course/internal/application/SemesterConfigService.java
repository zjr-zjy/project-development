package com.fjut.jw.course.internal.application;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fjut.jw.course.internal.model.SemesterConfig;
import com.fjut.jw.course.internal.repository.SemesterConfigRepository;
import com.fjut.jw.course.internal.web.dto.SectionTimeDto;
import com.fjut.jw.course.internal.web.dto.SemesterConfigCreateRequest;
import com.fjut.jw.course.internal.web.dto.SemesterConfigDetailDto;
import com.fjut.jw.course.internal.web.dto.SemesterConfigDto;
import com.fjut.jw.course.internal.web.dto.SemesterConfigUpdateRequest;
import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
import com.fjut.jw.shared.common.PageResult;
import com.fjut.jw.student.CollegeApi;
import com.fjut.jw.student.CollegeDto;
import com.fjut.jw.student.SemesterApi;
import com.fjut.jw.student.SemesterDto;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * 学期配置业务(FR-A2-C02,C-09):按学期码维护每天节次与起止时间映射,驱动课表渲染。
 * 学期主数据由 student 模块承载(经 SemesterApi 读取),本服务只补节次维度;
 * 节次拍板口径:每天 1~10 节(默认 5 大节 x 2 小节),映射可按学期配置;
 * 2026-12-12 走查拍板追加:节次映射可按学院差异化(college_id 非空为学院覆盖行,
 * 各学院初始状态一致——未携带映射创建时统一用默认 10 节);college_id 为 NULL 为全局默认行,
 * 详情解析规则:带 collegeId 时学院行优先、缺失回落全局行;不带时读全局行、
 * 全局行缺失回落该学期 id 最小配置行(兼容历史数据),全无配置返回 4012;
 * 配置行或学期主数据缺失统一返回 4012(SEMESTER_CONFIG_MISSING,引导先维护学期主数据);
 * 映射结构非法/学院主数据缺失/重复配置返回 9000(节次时间无专用错误码,同 C-08 场地编号口径)。
 */
@Service
public class SemesterConfigService {

    /** 节次号上限(拍板:每天 1~10 节) */
    private static final int MAX_SECTIONS = 10;

    /** HH:mm 严格格式(两位小时两位分钟) */
    private static final Pattern TIME_PATTERN = Pattern.compile("^([01]\\d|2[0-3]):[0-5]\\d$");

    /**
     * 默认节次映射:10 节 = 5 大节 x 2 小节(每节 45 分钟,间隔 10 分钟,午休/晚餐大空隙),
     * 创建未携带映射时采用,全局行与各学院行初始状态一致,可按学期/学院覆盖。
     */
    private static final List<SectionTimeDto> DEFAULT_SECTIONS = List.of(
            new SectionTimeDto(1, "08:00", "08:45"),
            new SectionTimeDto(2, "08:55", "09:40"),
            new SectionTimeDto(3, "10:00", "10:45"),
            new SectionTimeDto(4, "10:55", "11:40"),
            new SectionTimeDto(5, "14:00", "14:45"),
            new SectionTimeDto(6, "14:55", "15:40"),
            new SectionTimeDto(7, "16:00", "16:45"),
            new SectionTimeDto(8, "16:55", "17:40"),
            new SectionTimeDto(9, "19:00", "19:45"),
            new SectionTimeDto(10, "19:55", "20:40"));

    private final SemesterConfigRepository repository;
    private final SemesterApi semesterApi;
    private final CollegeApi collegeApi;
    private final ObjectMapper objectMapper;

    public SemesterConfigService(SemesterConfigRepository repository,
                                 SemesterApi semesterApi,
                                 CollegeApi collegeApi,
                                 ObjectMapper objectMapper) {
        this.repository = repository;
        this.semesterApi = semesterApi;
        this.collegeApi = collegeApi;
        this.objectMapper = objectMapper;
    }

    /**
     * 新增学期配置(C-09):学期主数据缺失返回 4012;学院主数据缺失/学期码重复/学院重复返回 9000;
     * 未携带映射用默认 10 节(全局与各学院初始状态一致),携带时逐项校验。
     */
    @Transactional
    public String create(SemesterConfigCreateRequest request) {
        String semesterCode = request.semesterCode().trim();
        requireSemesterMaster(semesterCode);
        Long collegeId = requireCollege(request.collegeId());
        if (collegeId == null) {
            if (repository.existsBySemesterCodeAndCollegeIdIsNull(semesterCode)) {
                throw new BusinessException(ErrorCode.PARAM_INVALID, "学期配置已存在:" + semesterCode);
            }
        } else if (repository.existsBySemesterCodeAndCollegeId(semesterCode, collegeId)) {
            throw new BusinessException(ErrorCode.PARAM_INVALID,
                    "该学院学期配置已存在:" + semesterCode + "/" + collegeId);
        }
        SemesterConfig config = new SemesterConfig();
        config.setSemesterCode(semesterCode);
        config.setCollegeId(collegeId);
        config.setSectionTimes(serialize(validate(request.sectionTimes() == null
                ? DEFAULT_SECTIONS : request.sectionTimes())));
        return String.valueOf(repository.save(config).getId());
    }

    /**
     * 编辑节次映射(C-09):学期码与学院维度不可修改,仅映射可改;配置缺失返回 4012。
     */
    @Transactional
    public void updateById(Long id, SemesterConfigUpdateRequest request) {
        SemesterConfig config = requireConfigById(id);
        config.setSectionTimes(serialize(validate(request.sectionTimes())));
        repository.save(config);
    }

    /**
     * 删除学期配置(C-09):物理删除;配置缺失返回 4012;
     * C-11 引入排课引用后须在删除前补引用校验(同场地删除口径)。
     */
    @Transactional
    public void deleteById(Long id) {
        SemesterConfig config = requireConfigById(id);
        repository.delete(config);
    }

    /**
     * 配置详情(C-09):节次映射 + 学期主数据合并视图,课表渲染一次取全;
     * 解析规则见类注释(学院行优先回落全局行);配置行或学期主数据任一缺失返回 4012。
     */
    @Transactional(readOnly = true)
    public SemesterConfigDetailDto getDetail(String semesterCode, Long collegeId) {
        SemesterConfig config = resolveConfig(semesterCode, collegeId);
        SemesterDto master = requireSemesterMaster(semesterCode);
        return new SemesterConfigDetailDto(config.getId(), config.getSemesterCode(),
                master.name(), master.startDate(), master.endDate(),
                master.teachingWeeks(), master.examStartWeek(), master.breakWeeks(),
                master.current(), parse(config.getSectionTimes()));
    }

    /**
     * 配置分页列表(C-09,管理员管理用):仅配置行自身字段 + 学院名称回填,
     * 按学期码排序,page 从 1 起、size 最大 100。
     */
    @Transactional(readOnly = true)
    public PageResult<SemesterConfigDto> list(int page, int size) {
        Page<SemesterConfig> result = repository.findAll(
                PageRequest.of(Math.max(page, 1) - 1, Math.min(Math.max(size, 1), 100),
                        Sort.by("semesterCode").and(Sort.by("id"))));
        Map<Long, String> collegeNames = collegeNameMap();
        return PageResult.of(result.map(config -> new SemesterConfigDto(config.getId(),
                config.getSemesterCode(), config.getCollegeId(),
                config.getCollegeId() == null ? null
                        : collegeNames.getOrDefault(config.getCollegeId(), "-"),
                parse(config.getSectionTimes()))));
    }

    /** 兼容保留:按学期码编辑全局默认行的节次映射(既有测试与调用方),配置缺失返回 4012 */
    @Transactional
    public void update(String semesterCode, SemesterConfigUpdateRequest request) {
        SemesterConfig config = repository.findBySemesterCodeAndCollegeIdIsNull(semesterCode)
                .orElseThrow(() -> missing(semesterCode));
        config.setSectionTimes(serialize(validate(request.sectionTimes())));
        repository.save(config);
    }

    /** 兼容保留:按学期码删除全局默认行(既有测试与调用方),配置缺失返回 4012 */
    @Transactional
    public void delete(String semesterCode) {
        SemesterConfig config = repository.findBySemesterCodeAndCollegeIdIsNull(semesterCode)
                .orElseThrow(() -> missing(semesterCode));
        repository.delete(config);
    }

    /**
     * 配置行解析:带 collegeId 时学院行优先、缺失回落全局行;不带时读全局行,
     * 全局行缺失回落该学期 id 最小配置行(兼容历史数据);全无配置返回 4012。
     */
    private SemesterConfig resolveConfig(String semesterCode, Long collegeId) {
        if (collegeId != null) {
            Optional<SemesterConfig> collegeRow = repository
                    .findBySemesterCodeAndCollegeId(semesterCode, collegeId);
            if (collegeRow.isPresent()) {
                return collegeRow.get();
            }
        }
        return repository.findBySemesterCodeAndCollegeIdIsNull(semesterCode)
                .or(() -> repository.findBySemesterCodeOrderByIdAsc(semesterCode)
                        .stream().findFirst())
                .orElseThrow(() -> missing(semesterCode));
    }

    private SemesterConfig requireConfigById(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> missing("id=" + id));
    }

    private BusinessException missing(String semesterCode) {
        return new BusinessException(ErrorCode.SEMESTER_CONFIG_MISSING, "学期配置缺失:" + semesterCode);
    }

    private SemesterDto requireSemesterMaster(String semesterCode) {
        SemesterDto master = semesterApi.getByCode(semesterCode);
        if (master == null) {
            throw new BusinessException(ErrorCode.SEMESTER_CONFIG_MISSING,
                    "学期主数据缺失:" + semesterCode + ",请先维护学期主数据");
        }
        return master;
    }

    /** 学院主数据校验(2026-12-12 拍板):null 放行为全局默认行,非空须存在于 college 主数据 */
    private Long requireCollege(Long collegeId) {
        if (collegeId == null) {
            return null;
        }
        boolean exists = collegeApi.listAll().stream()
                .anyMatch(c -> String.valueOf(collegeId).equals(c.id()));
        if (!exists) {
            throw new BusinessException(ErrorCode.PARAM_INVALID,
                    "学院不存在:" + collegeId + ",请先在主数据维护");
        }
        return collegeId;
    }

    /** 学院 id → 名称映射(列表展示用;学院被删后的孤儿行由调用方兜底显示 "-") */
    private Map<Long, String> collegeNameMap() {
        Map<Long, String> map = new HashMap<>();
        collegeApi.listAll().forEach(c -> map.put(Long.valueOf(c.id()), c.name()));
        return map;
    }

    /**
     * 节次映射校验(C-09):非空且不超过 10 节;节次号从 1 起连续递增;
     * 时间为 HH:mm 且结束晚于开始;相邻节次不重叠(允许空隙)。违规统一 9000。
     */
    private List<SectionTimeDto> validate(List<SectionTimeDto> sections) {
        if (sections == null || sections.isEmpty()) {
            throw new BusinessException(ErrorCode.PARAM_INVALID, "节次映射不能为空");
        }
        if (sections.size() > MAX_SECTIONS) {
            throw new BusinessException(ErrorCode.PARAM_INVALID,
                    "节次数不得超过 " + MAX_SECTIONS + " 节:" + sections.size());
        }
        LocalTime previousEnd = null;
        for (int i = 0; i < sections.size(); i++) {
            SectionTimeDto section = sections.get(i);
            if (section == null || section.no() == null) {
                throw new BusinessException(ErrorCode.PARAM_INVALID, "节次号缺失(第 " + (i + 1) + " 项)");
            }
            if (section.no() != i + 1) {
                throw new BusinessException(ErrorCode.PARAM_INVALID,
                        "节次号须从 1 起连续递增,期望 " + (i + 1) + " 实际 " + section.no());
            }
            LocalTime start = parseTime(section.startTime(), section.no(), true);
            LocalTime end = parseTime(section.endTime(), section.no(), false);
            if (!end.isAfter(start)) {
                throw new BusinessException(ErrorCode.PARAM_INVALID,
                        "节次 " + section.no() + " 结束时间须晚于开始时间");
            }
            if (previousEnd != null && start.isBefore(previousEnd)) {
                throw new BusinessException(ErrorCode.PARAM_INVALID,
                        "节次 " + section.no() + " 与上一节重叠");
            }
            previousEnd = end;
        }
        return sections;
    }

    private LocalTime parseTime(String value, int no, boolean start) {
        if (value == null || !TIME_PATTERN.matcher(value).matches()) {
            throw new BusinessException(ErrorCode.PARAM_INVALID,
                    "节次 " + no + " 时间格式须为 HH:mm:" + value);
        }
        return LocalTime.parse(value);
    }

    private List<SectionTimeDto> parse(String json) {
        try {
            return objectMapper.readValue(json, new TypeReference<List<SectionTimeDto>>() {
            });
        } catch (Exception ex) {
            throw new BusinessException(ErrorCode.PARAM_INVALID, "节次映射数据损坏:" + json);
        }
    }

    private String serialize(List<SectionTimeDto> sections) {
        try {
            return objectMapper.writeValueAsString(sections);
        } catch (Exception ex) {
            throw new BusinessException(ErrorCode.PARAM_INVALID, "节次映射序列化失败");
        }
    }
}
