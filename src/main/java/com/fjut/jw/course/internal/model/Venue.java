package com.fjut.jw.course.internal.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 场地实体(course 模块内部,不对模块外暴露)。
 * 表结构由 Flyway V7002 管理(C-08);venue_id 为 8 字符业务主键,可读可解析:
 * 楼栋号(校区码+楼型码+栋序2位)+楼层+房间序,如 GJ01-302;不设代理键、不提供物理删除。
 */
@Entity
@Table(name = "venue")
public class Venue {

    /** 场地编号,创建后不可修改 */
    @Id
    @Column(name = "venue_id", nullable = false, length = 8)
    private String venueId;

    /** 场地名称,种子=编号本身,管理员可修正 */
    @Column(nullable = false, length = 30)
    private String venueName;

    /** 楼栋号,由编号推导 */
    @Column(name = "building_code", nullable = false, length = 4)
    private String buildingCode;

    /** 校区:G鼓山/B旗山北/N旗山南 */
    @Column(nullable = false, length = 1)
    private String campus;

    /** 楼型:J教学楼/S实验楼 */
    @Column(name = "building_type", nullable = false, length = 1)
    private String buildingType;

    /** 楼层 1~6 */
    @Column(nullable = false)
    private Integer floor;

    /** 房间序:教学楼 1~8,实验楼 1~6 */
    @Column(name = "room_seq", nullable = false)
    private Integer roomSeq;

    /** TEACH教室/LAB实验室,与楼型一致 */
    @Column(name = "venue_type", nullable = false, length = 10)
    private String venueType;

    /** 容量:普通60/阶梯150/实验室40,手工新增允许 1~999 */
    @Column(nullable = false)
    private Integer capacity;

    /** 可用/停用,停用场地不可排课与预约(C-11/C-12 按此校验) */
    @Column(nullable = false, length = 10)
    private String status;

    public String getVenueId() {
        return venueId;
    }

    public void setVenueId(String venueId) {
        this.venueId = venueId;
    }

    public String getVenueName() {
        return venueName;
    }

    public void setVenueName(String venueName) {
        this.venueName = venueName;
    }

    public String getBuildingCode() {
        return buildingCode;
    }

    public void setBuildingCode(String buildingCode) {
        this.buildingCode = buildingCode;
    }

    public String getCampus() {
        return campus;
    }

    public void setCampus(String campus) {
        this.campus = campus;
    }

    public String getBuildingType() {
        return buildingType;
    }

    public void setBuildingType(String buildingType) {
        this.buildingType = buildingType;
    }

    public Integer getFloor() {
        return floor;
    }

    public void setFloor(Integer floor) {
        this.floor = floor;
    }

    public Integer getRoomSeq() {
        return roomSeq;
    }

    public void setRoomSeq(Integer roomSeq) {
        this.roomSeq = roomSeq;
    }

    public String getVenueType() {
        return venueType;
    }

    public void setVenueType(String venueType) {
        this.venueType = venueType;
    }

    public Integer getCapacity() {
        return capacity;
    }

    public void setCapacity(Integer capacity) {
        this.capacity = capacity;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }
}
