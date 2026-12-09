package com.fjut.jw.course.internal.repository;

import com.fjut.jw.course.internal.model.Venue;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * 场地数据访问(C-08)。分页组合查询通过 Specification 实现;
 * venue_id 为业务主键,新增前 existsById 校验,数据库 uk_venue_building_floor_seq 为最终兜底。
 */
public interface VenueRepository extends JpaRepository<Venue, String>, JpaSpecificationExecutor<Venue> {
}
