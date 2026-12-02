package com.fjut.jw;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

/**
 * 模块边界守护测试(A-09)。
 * 检查:模块间无循环依赖、没有模块访问其他模块的 internal 包、所有显式声明的依赖都被遵守。
 * 越界 import 会在这里直接失败。任何提交前必须通过本测试。
 */
class ModuleStructureTest {

    @Test
    void verifiesModularStructure() {
        ApplicationModules.of(JwApplication.class).verify();
    }
}
