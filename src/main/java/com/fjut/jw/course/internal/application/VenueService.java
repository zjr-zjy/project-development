package com.fjut.jw.course.internal.application;

import com.fjut.jw.course.internal.model.Venue;
import com.fjut.jw.course.internal.repository.VenueRepository;
import com.fjut.jw.course.internal.web.dto.VenueCreateRequest;
import com.fjut.jw.course.internal.web.dto.VenueDto;
import com.fjut.jw.course.internal.web.dto.VenueStatusChangeRequest;
import com.fjut.jw.course.internal.web.dto.VenueUpdateRequest;
import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
import com.fjut.jw.shared.common.PageResult;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 场地主数据业务(FR-A2-C01,C-08)。
 * 楼栋清单为唯一取值来源:校区/楼型/楼层/房间序/场地类型全部由编号推导,TEACH/LAB 与楼型强一致(J→TEACH,S→LAB);
 * 编号重复、楼栋不在清单、楼层/房间序超限统一返回 9000(场地编号暂无专用错误码,错误码表由 A-12 维护,任务日志已注明);
 * 删除为物理删除,当前无排课/预约引用表,C-11 引入 schedule 后须在删除前补引用校验。
 */
@Service
public class VenueService {

    /** 楼栋清单:楼栋号 -> 层数(任务书 C-08,共 16 栋 88 层;新增楼栋须同步任务书与编号规则约定) */
    private static final Map<String, Integer> BUILDING_FLOORS = Map.ofEntries(
            Map.entry("GJ01", 5), Map.entry("GS01", 5),
            Map.entry("BJ01", 6), Map.entry("BJ02", 6), Map.entry("BJ03", 6),
            Map.entry("BJ04", 6), Map.entry("BJ05", 6),
            Map.entry("BS01", 6), Map.entry("BS02", 6), Map.entry("BS03", 6),
            Map.entry("NJ01", 5), Map.entry("NJ02", 5), Map.entry("NJ03", 5), Map.entry("NJ04", 5),
            Map.entry("NS01", 5), Map.entry("NS02", 5));

    /** 每层间数:教学楼 8 间、实验楼 6 间 */
    private static final int TEACH_ROOMS_PER_FLOOR = 8;
    private static final int LAB_ROOMS_PER_FLOOR = 6;

    private final VenueRepository repository;

    public VenueService(VenueRepository repository) {
        this.repository = repository;
    }

    /**
     * 新增场地(FR-A2-C01):编号重复返回 9000;楼栋/楼层/房间序按楼栋清单校验;
     * 名称缺省取编号,状态初始可用。
     */
    @Transactional
    public String create(VenueCreateRequest request) {
        String venueId = request.venueId().trim();
        if (repository.existsById(venueId)) {
            throw new BusinessException(ErrorCode.PARAM_INVALID, "场地编号已存在:" + venueId);
        }
        Venue venue = parse(venueId);
        venue.setVenueId(venueId);
        venue.setVenueName(hasText(request.venueName()) ? request.venueName().trim() : venueId);
        venue.setCapacity(request.capacity());
        venue.setStatus("可用");
        return repository.save(venue).getVenueId();
    }

    /**
     * 编辑场地(FR-A2-C01):编号与推导字段不可修改,仅名称与容量可改。
     */
    @Transactional
    public void update(String venueId, VenueUpdateRequest request) {
        Venue venue = requireVenue(venueId);
        venue.setVenueName(request.venueName().trim());
        venue.setCapacity(request.capacity());
        repository.save(venue);
    }

    /**
     * 状态变更(C-08):可用/停用,停用场地不可排课与预约(C-11/C-12 校验)。
     */
    @Transactional
    public void changeStatus(String venueId, VenueStatusChangeRequest request) {
        Venue venue = requireVenue(venueId);
        venue.setStatus(request.status());
        repository.save(venue);
    }

    /**
     * 删除场地(C-08):物理删除;C-11 引入排课引用后须先校验引用再删除。
     */
    @Transactional
    public void delete(String venueId) {
        requireVenue(venueId);
        repository.deleteById(venueId);
    }

    /**
     * 场地详情(FR-A2-C01)。
     */
    @Transactional(readOnly = true)
    public VenueDto get(String venueId) {
        return toDto(requireVenue(venueId));
    }

    /**
     * 组合分页查询(FR-A2-C01):校区/楼栋/楼层/类型/容量下限/状态过滤,按编号排序,page 从 1 起、size 最大 100。
     */
    @Transactional(readOnly = true)
    public PageResult<VenueDto> list(String campus, String building, Integer floor, String venueType,
                                     Integer minCapacity, String status, int page, int size) {
        Specification<Venue> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (hasText(campus)) {
                predicates.add(cb.equal(root.get("campus"), campus.trim()));
            }
            if (hasText(building)) {
                predicates.add(cb.equal(root.get("buildingCode"), building.trim()));
            }
            if (floor != null) {
                predicates.add(cb.equal(root.get("floor"), floor));
            }
            if (hasText(venueType)) {
                predicates.add(cb.equal(root.get("venueType"), venueType.trim()));
            }
            if (minCapacity != null) {
                predicates.add(cb.ge(root.get("capacity"), minCapacity));
            }
            if (hasText(status)) {
                predicates.add(cb.equal(root.get("status"), status.trim()));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        Page<Venue> result = repository.findAll(spec,
                PageRequest.of(Math.max(page, 1) - 1, Math.min(Math.max(size, 1), 100), Sort.by("venueId")));
        return PageResult.of(result.map(this::toDto));
    }

    /**
     * 编号解析与楼栋清单校验:楼栋必须在 16 栋清单内,楼层不超该栋层数,房间序不超每层间数。
     * 编号格式已由请求 @Pattern 保证(8 字符,楼层 1~6),此处只做业务校验与字段推导。
     */
    private Venue parse(String venueId) {
        String building = venueId.substring(0, 4);
        int floor = Integer.parseInt(venueId.substring(5, 6));
        int roomSeq = Integer.parseInt(venueId.substring(6, 8));
        Integer maxFloor = BUILDING_FLOORS.get(building);
        if (maxFloor == null) {
            throw new BusinessException(ErrorCode.PARAM_INVALID, "楼栋号不在场地楼栋清单:" + building);
        }
        if (floor > maxFloor) {
            throw new BusinessException(ErrorCode.PARAM_INVALID,
                    "楼层超出 " + building + " 层数(" + maxFloor + " 层):" + venueId);
        }
        boolean teach = building.charAt(1) == 'J';
        int roomsPerFloor = teach ? TEACH_ROOMS_PER_FLOOR : LAB_ROOMS_PER_FLOOR;
        if (roomSeq > roomsPerFloor) {
            throw new BusinessException(ErrorCode.PARAM_INVALID,
                    "房间序超出每层间数(" + roomsPerFloor + " 间):" + venueId);
        }
        Venue venue = new Venue();
        venue.setBuildingCode(building);
        venue.setCampus(building.substring(0, 1));
        venue.setBuildingType(building.substring(1, 2));
        venue.setFloor(floor);
        venue.setRoomSeq(roomSeq);
        venue.setVenueType(teach ? "TEACH" : "LAB");
        return venue;
    }

    private Venue requireVenue(String venueId) {
        return repository.findById(venueId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID, "场地不存在:" + venueId));
    }

    private VenueDto toDto(Venue venue) {
        return new VenueDto(venue.getVenueId(), venue.getVenueName(), venue.getCampus(),
                venue.getBuildingCode(), venue.getBuildingType(), venue.getFloor(),
                venue.getRoomSeq(), venue.getVenueType(), venue.getCapacity(), venue.getStatus());
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
