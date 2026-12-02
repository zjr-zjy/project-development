package com.fjut.jw;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 学校教务管理系统 - 整个系统唯一的启动类。
 * 模块化单体(Spring Modulith):shared/student/teacher/course/enrollment/grade 六个模块,
 * 编译为单个 jar 包、单进程运行。
 */
@SpringBootApplication
public class JwApplication {

    public static void main(String[] args) {
        SpringApplication.run(JwApplication.class, args);
    }
}
