package com.fjut.jw;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModule;
import org.springframework.modulith.core.ApplicationModules;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 模块边界守护测试(A-09 一期六模块;A-11 二期升级七模块,新增 application)。
 * 检查:模块间无循环依赖、没有模块访问其他模块的 internal 包、所有显式声明的依赖都被遵守。
 * application 模块声明 allowedDependencies={"shared"},其目录违规引用其他模块
 * (含 internal 包)会被 verify() 直接拦截。任何提交前必须通过本测试。
 */
class ModuleStructureTest {

    @Test
    void verifiesModularStructure() {
        ApplicationModules.of(JwApplication.class).verify();
    }

    @Test
    void sevenModulesWithApplicationRegistered() {
        ApplicationModules modules = ApplicationModules.of(JwApplication.class);
        List<String> names = new ArrayList<>();
        for (ApplicationModule module : modules) {
            names.add(module.getName());
        }
        assertEquals(7, names.size(), "应为七个应用模块,实际:" + names);
        assertTrue(names.contains("application"), "application 第七模块必须纳入 Modulith 校验,实际:" + names);
    }
}
