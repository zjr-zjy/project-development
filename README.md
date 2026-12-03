# 学校教务管理系统

网络应用技术课程大作业。模块化单体:一个 Maven 工程、一个进程,按教务业务拆成六个模块,模块之间只通过根包公开 API 和领域事件通信,边界由 `ApplicationModules.verify()` 守护。

## 技术栈

| 类别 | 选型 | 版本 |
|---|---|---|
| JDK | Eclipse Temurin | 21 |
| 构建 | Maven(含 mvnw) | 3.9.9 |
| 后端 | Spring Boot | 3.3.13 |
| 模块框架 | Spring Modulith | 1.2.13 |
| 持久层 | Spring Data JPA | 随 Boot |
| 数据库迁移 | Flyway | 随 Boot |
| 数据库 | MySQL | 8.0 |
| 安全 | Spring Security(Session + CSRF) | 随 Boot |
| 接口文档 | springdoc-openapi | 2.6.0 |
| 前端 | Vue + Ant Design Vue + Vite | 3.5 / 4.2 / 8.4 |
| 运行环境 | Node.js + npm | 24 / 11 |

> JDK 用 21,不要用 26。Spring Boot 3.3 官方兼容到 Java 24,26 可能遇到字节码兼容问题。springdoc 固定 2.6.0:2.8.x 依赖 Spring 6.2,在 Boot 3.3 上会 `NoClassDefFoundError`。

## 快速启动

### 1. 数据库

MySQL 8.0 本机服务启动后,建开发库(只需一次):

```sql
CREATE DATABASE jw_dev CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

表结构由 Flyway 自动创建,不要手工建表。数据库密码不提交仓库,启动前设置环境变量:

```bat
set DB_PASSWORD=你的本机MySQL密码
```

### 2. 后端(8081)

```bat
mvnw.cmd spring-boot:run
```

- 接口地址 `http://localhost:8081`,统一前缀 `/api`
- Swagger UI `http://localhost:8081/swagger-ui.html`
- OpenAPI JSON `http://localhost:8081/v3/api-docs`
- 8080 被本机 NI WebServer 占用,所以项目固定用 8081

### 3. 前端(5173)

```bash
cd frontend
npm install
npm run dev
```

访问 `http://localhost:5173`。Vite 已配置把 `/api` 代理到 8081。

### 初始管理员

用户名 `admin`。初始密码不写在仓库和文档里,由管理员通过安全渠道获取;首次登录后立即修改。

## 目录结构

```
jw/
├─ pom.xml / mvnw / mvnw.cmd
├─ docs/                          # 任务日志、节点表、接口规范、错误码、自测清单
├─ src/main/java/com/fjut/jw/
│  ├─ JwApplication.java
│  ├─ shared/                     # A:通用底座(OPEN)
│  │  ├─ account/ security/ audit/ ports/   # 根包公开 API
│  │  └─ internal/                # controller/service/repository/entity
│  ├─ student/ teacher/           # B
│  ├─ course/                     # C
│  ├─ enrollment/                 # D
│  └─ grade/                      # E
├─ src/main/resources/
│  ├─ application.yml / application-dev.yml / application-prod.yml
│  └─ db/migration/{shared,student,teacher,course,enrollment,grade}/
├─ src/test/java/com/fjut/jw/
└─ frontend/                      # Vue 3 + Ant Design Vue
```

## 模块与分工

| 模块 | 主责 | 内容 | 状态 |
|---|---|---|---|
| shared | A | 工程骨架、登录权限、账户管理、审计、统一规范 | 已完成 A-01 ~ A-10 |
| student | B | 学籍管理 | 待角色 B |
| teacher | B | 教师档案 | 待角色 B |
| course | C | 课程与开课 | 待角色 C |
| enrollment | D | 选课、退课、名单 | 待角色 D |
| grade | E | 成绩录入、发布、统计 | 待角色 E |

模块依赖写在各自 `package-info.java` 的 `allowedDependencies` 里;`shared` 是 OPEN 模块,其余模块只能访问对方根包,不能碰 `internal`。跨模块越界会在 `ModuleStructureTest` 直接失败。

## shared 对外公开能力

```java
// 角色 B 创建学籍/教师档案时,在同一事务内建账户;用户名=学号/工号
Long accountId = accountApi.createLinkedAccount(studentNo, Role.STUDENT, studentId);

// 退学/毕业时禁用账户
accountApi.disableByRef(Role.STUDENT, studentId);

// 任意模块取当前登录用户
CurrentUserDto user = currentUserService.currentUser();
currentUserService.requireRole(Role.ADMIN);

// 业务细节较多的审计直接调 API
auditApi.record(new AuditCommand(operatorId, "GRADE_UPDATE", "GRADE", gradeId,
        "SUCCESS", "修改平时分", ip));
```

Controller 上的简单动作可以直接加注解,由切面自动记录成功/失败、操作人、对象和 IP:

```java
@Audited(action = "GRADE_PUBLISH", objectType = "COURSE", objectId = "#courseId")
@PostMapping("/{courseId}/publish")
public ApiResponse<Void> publish(@PathVariable Long courseId) { ... }
```

统一返回、分页与错误码:

```java
return ApiResponse.ok(data);              // { code:0, message:"OK", data }
return ApiResponse.ok(PageResult.of(page));
throw new BusinessException(ErrorCode.USERNAME_EXISTS);
```

## 测试

```bat
set DB_PASSWORD=你的本机MySQL密码
mvnw.cmd test
```

当前 28 个用例:认证流程 9、角色访问矩阵 6、账户管理 9、审计切面 2、模块边界 1、OpenAPI 1。前端构建:

```bash
cd frontend && npm run build
```

## 规范与文档

- [接口规范](docs/接口规范.md):统一返回、错误码分段、分页、认证、CSRF
- [错误码表](docs/错误码.md):1001-1008、9000、9001,以及 2xxx-6xxx 预留段
- [联调约定](docs/联调约定.md):地址、curl 登录流程、模块归属、检查表
- [开发规范](docs/开发规范.md):模块边界、Flyway、事务、权限、敏感信息
- [自测清单](docs/自测清单.md):自动用例与手工验收步骤
- [提交规范](docs/提交规范.md):分支、提交模板
- [任务日志](docs/任务日志.md) / [节点顺序表](docs/节点顺序表.md):五主机协作进度

## 已知限制

- IntelliJ IDEA 社区版 2024.3 没有 Spring/Modulith 插件,用 Maven 面板和主类运行即可,不影响开发。
- 学籍、教师、课程、选课、成绩页面目前是占位页,由角色 B/C/D/E 接入。
- 审计日志保留 180 天是运维要求,当前只负责写入,归档策略部署时配置。
- Git 远程仓库地址由管理员补充;推送前把本机 git 身份改成真实姓名和邮箱。
