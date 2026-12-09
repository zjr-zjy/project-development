package com.fjut.jw.student.internal.repository;

import com.fjut.jw.student.internal.model.Semester;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

/**
 * 学期主数据数据访问。uk_semester_code 为唯一兜底;
 * 当前学期标志唯一性由 clearCurrent + 保存本行在同一事务内强制。
 */
public interface SemesterRepository extends JpaRepository<Semester, Long>,
        JpaSpecificationExecutor<Semester> {

    Optional<Semester> findBySemesterCode(String semesterCode);

    Optional<Semester> findByCurrentTrue();

    boolean existsBySemesterCode(String semesterCode);

    /** 置空当前学期标志:切换当前学期时先执行,再保存新标志行,同一事务;
     * clearAutomatically 清空一级缓存,避免 bulk update 与持久化上下文不同步 */
    @Modifying(clearAutomatically = true)
    @Query("UPDATE Semester s SET s.current = false WHERE s.current = true")
    void clearCurrent();
}
