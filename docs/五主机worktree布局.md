# 二期五主机 worktree 布局（2026-12-09 生效）

五个 AI 会话共用一台电脑与一个仓库，此前多次发生分支互相踩踏。自本约定生效起，**每个会话只允许在自己的 worktree 目录内工作**。

## 目录与分支映射

| 主机 | 工作目录（绝对路径） | 锁定分支 |
|---|---|---|
| A | C:\Users\18985\Desktop\大学文件夹\网络应用技术\作业\worktrees\host-a | feature/a2 |
| B | C:\Users\18985\Desktop\大学文件夹\网络应用技术\作业\worktrees\host-b | feature/b2 |
| C | C:\Users\18985\Desktop\大学文件夹\网络应用技术\作业\worktrees\host-c | feature/c2 |
| D | C:\Users\18985\Desktop\大学文件夹\网络应用技术\作业\KeLong-d2 | feature/d2 |
| E | C:\Users\18985\Desktop\大学文件夹\网络应用技术\作业\KeLong（主仓） | feature/e2 |

- 二期分支均自 main（eee47bd）建立，b2/c2 已由 E 推送远端，a2/d2 已由 A/D 推送远端。
- 主仓 KeLong 目录为 E 专用；其余会话不得在 KeLong 目录下 checkout、提交或改文件。

## 工作纪律

1. 开工前 `git branch --show-current` 确认在自己目录且分支正确。
2. 提交前 `git status` 确认只暂存本主机改动；发现他人未提交修改时不 checkout/reset/stash，报告管理员。
3. 节点完成后按既有惯例：合并 main → 推送 main 与本主机分支。
4. 任务日志仍只在 `docs/任务日志.md` 本主机小节追加。

## 历史遗留（主机 A 待整理）

提交 `ffee135`（A-11 代码：application/package-info.java + ModuleStructureTest 七模块断言）被 A 会话误提交在 feature/e2 分支上。A 会话应将该改动迁回 feature/a2（或由管理员合入 main），E 侧不处理他人提交。
