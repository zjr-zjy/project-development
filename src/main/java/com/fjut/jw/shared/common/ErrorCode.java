package com.fjut.jw.shared.common;

import org.springframework.http.HttpStatus;

/**
 * 全系统错误码(LA-01 规范;A-12 二期扩容):
 * 1xxx 认证与账户,2xxx 学籍,3xxx 教师,4xxx 课程与排课场地,5xxx 选课,6xxx 成绩与成绩扩展,
 * 7xxx 申请(application),9xxx 通用。
 * 业务失败返回 HTTP 200 且 code 非 0;1004 未认证 401,1005 越权 403,9001 系统异常 500。
 */
public enum ErrorCode {

    // 1xxx 认证与账户
    USERNAME_OR_PASSWORD_ERROR(1001, "用户名或密码错误", HttpStatus.OK),
    ACCOUNT_DISABLED(1002, "账户已禁用,请联系管理员", HttpStatus.OK),
    ACCOUNT_LOCKED(1003, "账户已锁定,请稍后再试", HttpStatus.OK),
    UNAUTHORIZED(1004, "未登录或会话已过期", HttpStatus.UNAUTHORIZED),
    FORBIDDEN(1005, "无权限访问", HttpStatus.FORBIDDEN),
    OLD_PASSWORD_ERROR(1006, "原密码错误", HttpStatus.OK),
    PASSWORD_INVALID(1007, "新密码不符合要求:8-20位,须包含字母和数字", HttpStatus.OK),
    USERNAME_EXISTS(1008, "用户名已存在", HttpStatus.OK),

    // 2xxx 学籍(B 维护)
    STUDENT_NO_EXISTS(2001, "学号已存在", HttpStatus.OK),
    STUDENT_NO_IMMUTABLE(2002, "学号不可修改", HttpStatus.OK),
    STUDENT_STATUS_INVALID(2003, "学籍状态不允许该操作", HttpStatus.OK),
    IMPORT_FILE_INVALID(2005, "导入文件格式或模板错误", HttpStatus.OK),
    IMPORT_DATA_INVALID(2006, "导入数据校验失败,未写入任何记录", HttpStatus.OK),

    // 2xxx 续段 学籍主数据(B 维护,A-12 扩容口径)
    COLLEGE_NO_EXISTS(2007, "学院号已存在", HttpStatus.OK),
    COLLEGE_DELETE_DENIED(2008, "学院不可删除:已被专业引用或为校级教务处哨兵行", HttpStatus.OK),
    MAJOR_NO_EXISTS(2009, "专业号已存在", HttpStatus.OK),
    MAJOR_NO_INVALID(2010, "专业号非法,须为所属学院号+两位院内序号", HttpStatus.OK),
    MOE_CODE_EXISTS(2011, "教育部代码已对照其他专业", HttpStatus.OK),
    SEMESTER_CODE_EXISTS(2012, "学期码已存在", HttpStatus.OK),
    SEMESTER_DATE_INVALID(2013, "学期起止日期或考试周配置不合法", HttpStatus.OK),
    SEMESTER_CURRENT_LOCKED(2014, "当前学期不可删除,请先切换当前学期标志", HttpStatus.OK),

    // 2xxx 续段 学籍关联扩展(B 维护,B-10)
    STUDENT_MAJOR_NOT_EXISTS(2015, "专业号不存在", HttpStatus.OK),
    STUDENT_COLLEGE_NOT_EXISTS(2016, "学院号不存在", HttpStatus.OK),
    STUDENT_COLLEGE_MAJOR_MISMATCH(2017, "学院号与专业号不匹配", HttpStatus.OK),

    // 3xxx 教师(B 维护)
    TEACHER_NO_EXISTS(3001, "工号已存在", HttpStatus.OK),
    TEACHER_NO_IMMUTABLE(3002, "工号不可修改", HttpStatus.OK),
    TEACHER_SUSPENDED(3003, "教师已停用", HttpStatus.OK),

    // 4xxx 课程(C 维护)
    COURSE_NO_SEMESTER_EXISTS(4001, "课程编号与学期已存在", HttpStatus.OK),
    CAPACITY_BELOW_SELECTED(4002, "容量不得低于已选人数", HttpStatus.OK),
    COURSE_STATUS_INVALID(4003, "课程状态不允许该操作", HttpStatus.OK),
    TEACHER_UNAVAILABLE(4004, "任课教师不可用", HttpStatus.OK),
    CREDITS_OR_HOURS_INVALID(4005, "学分或学时不合法", HttpStatus.OK),
    RECOUNT_FAILED(4007, "选课人数重算失败", HttpStatus.OK),

    // 4xxx 续段 排课与场地(C 维护,A-12 登记)
    VENUE_TIME_CONFLICT(4008, "场地在该时段已被占用", HttpStatus.OK),
    TEACHER_TIME_CONFLICT(4009, "教师在该时段已有排课", HttpStatus.OK),
    WEEK_PATTERN_INVALID(4010, "周次格式非法", HttpStatus.OK),
    SCHEDULE_DEADLINE_PASSED(4011, "排课已截止,不允许调整", HttpStatus.OK),
    SEMESTER_CONFIG_MISSING(4012, "学期配置缺失,请先维护学期主数据", HttpStatus.OK),

    // 5xxx 选课(D 维护)
    ENROLL_STUDENT_STATUS_DENIED(5001, "学籍状态非在读,无选课资格", HttpStatus.OK),
    ENROLL_CAPACITY_FULL(5002, "课程余量不足", HttpStatus.OK),
    ENROLL_COURSE_NOT_OPEN(5003, "课程不在开放选课状态", HttpStatus.OK),
    ENROLL_DUPLICATED(5004, "已选过该课程", HttpStatus.OK),
    ENROLL_DROP_WINDOW_CLOSED(5005, "退课窗口已关闭", HttpStatus.OK),
    ENROLL_GRADE_LOCKED(5006, "成绩已录入或已发布,不可退课", HttpStatus.OK),
    ENROLL_RECORD_NOT_FOUND(5007, "选课记录不存在或不属于当前学生", HttpStatus.OK),
    ENROLL_CONFLICT_RETRY(5008, "操作繁忙,请稍后重试", HttpStatus.OK),
    // 二期验收走查加固(D 维护):学分上限与排课冲突实时拦截
    ENROLL_CREDIT_LIMIT_EXCEEDED(5010, "超出每学期 20 学分选课上限", HttpStatus.OK),
    ENROLL_TIME_CONFLICT(5011, "与已选课程上课时间冲突", HttpStatus.OK),
    ENROLL_VENUE_CONFLICT(5012, "上课教室在该时段已被其他课程占用", HttpStatus.OK),

    // 6xxx 成绩(E 维护)
    GRADE_SCORE_OUT_OF_RANGE(6001, "成绩必须在 0~100 之间", HttpStatus.OK),
    GRADE_RECORD_NOT_IN_COURSE(6002, "成绩记录不存在或不属于该课程", HttpStatus.OK),
    GRADE_PUBLISH_INCOMPLETE(6003, "存在未录入成绩的学生,不能发布", HttpStatus.OK),
    GRADE_VERSION_CONFLICT(6004, "数据已被他人修改,请刷新后重试", HttpStatus.OK),
    GRADE_PUBLISHED_IMMUTABLE(6005, "成绩已发布,教师不可修改", HttpStatus.OK),
    GRADE_ENROLLMENT_INACTIVE(6006, "选课已失效,不能录入成绩", HttpStatus.OK),
    GRADE_BATCH_TOO_LARGE(6007, "单次批量保存不能超过 100 条", HttpStatus.OK),
    GRADE_ENTRY_PERIOD_NOT_OPEN(6008, "当前不在成绩录入期内或录入期未配置", HttpStatus.OK),
    GRADE_NOT_PUBLISHED(6009, "成绩未发布,仅教师可修改未发布成绩", HttpStatus.OK),
    GRADE_RATIO_LOCKED(6010, "成绩比例已锁定,改动需走成绩提交返回申请", HttpStatus.OK),
    GRADE_COMPONENT_INVALID(6011, "分项成绩非法或分项不完整", HttpStatus.OK),
    GRADE_EXPERIMENT_TEACHER_ONLY(6012, "实验成绩仅教师可写,管理员代录时实验列锁定留空", HttpStatus.OK),
    GRADE_RATIO_SUM_INVALID(6013, "比例合计不等于 100", HttpStatus.OK),

    // 7xxx 申请(D 维护,A-12 登记,application 第七模块)
    APPLICATION_TYPE_INVALID(7001, "申请类型非法", HttpStatus.OK),
    APPLICATION_CONTENT_MISSING(7002, "申请内容字段缺失", HttpStatus.OK),
    APPLICATION_STATUS_NOT_PENDING(7003, "申请非待审核状态,不可操作", HttpStatus.OK),
    APPLICATION_APPLICANT_DENIED(7004, "管理员与学生不可发起申请,申请人仅限教师", HttpStatus.OK),
    APPLICATION_SIDE_EFFECT_FAILED(7005, "审核通过后的副作用执行失败", HttpStatus.OK),
    APPLICATION_ATTACHMENT_INVALID(7006, "附件超过大小限制或类型不允许", HttpStatus.OK),
    APPLICATION_NOT_FOUND(7007, "申请不存在或不属于当前用户", HttpStatus.OK),

    // 9xxx 通用
    PARAM_INVALID(9000, "参数校验失败", HttpStatus.OK),
    SYSTEM_ERROR(9001, "系统异常,请稍后再试", HttpStatus.INTERNAL_SERVER_ERROR);

    private final int code;
    private final String message;
    private final HttpStatus httpStatus;

    ErrorCode(int code, String message, HttpStatus httpStatus) {
        this.code = code;
        this.message = message;
        this.httpStatus = httpStatus;
    }

    public int getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }

    public HttpStatus getHttpStatus() {
        return httpStatus;
    }
}
