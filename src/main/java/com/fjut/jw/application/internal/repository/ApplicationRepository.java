package com.fjut.jw.application.internal.repository;

import com.fjut.jw.application.internal.model.Application;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * 通用申请仓库(application 模块内部)。
 * app_id 为业务主键(SQ 规则),流水号生成依赖"同类型同日最大申请号"查询:
 * app_id 定长且流水右对齐,按 app_id 降序取首行即当日最大流水。
 */
public interface ApplicationRepository extends JpaRepository<Application, String> {

    /**
     * 取指定类型、指定日期前缀(SQ+类别码+yyMMdd)下的最大申请号。
     */
    Optional<Application> findTopByTypeAndAppIdStartingWithOrderByAppIdDesc(String type, String prefix);

    /**
     * 按申请人(学号/工号)与类别码取全部申请(我的场地占用查询按 Y 类申请反查占用账本)。
     */
    List<Application> findByApplicantIdAndType(String applicantId, String type);
}
