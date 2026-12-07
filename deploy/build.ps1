# deploy/build.ps1(LE-02,角色 E)
# 一键构建前后端发布产物:后端可执行 JAR + 前端 SPA 静态文件,集中输出到 deploy\dist。
# 产物:deploy\dist\jw.jar 与 deploy\dist\frontend\(对应 nginx/jw.conf 的 root)
$ErrorActionPreference = "Stop"
$Root = Split-Path -Parent $PSScriptRoot

Write-Host "== 1/3 后端打包(跳过测试,回归由 mvnw test 承担) =="
Push-Location $Root
& .\mvnw.cmd -q -DskipTests package
if ($LASTEXITCODE -ne 0) { Pop-Location; throw "后端打包失败" }
Pop-Location

Write-Host "== 2/3 前端构建 =="
Push-Location "$Root\frontend"
if (-not (Test-Path node_modules)) { & npm ci }
& npm run build
if ($LASTEXITCODE -ne 0) { Pop-Location; throw "前端构建失败" }
Pop-Location

Write-Host "== 3/3 收集发布产物 =="
$Dist = "$Root\deploy\dist"
if (Test-Path $Dist) { Remove-Item $Dist -Recurse -Force }
New-Item -ItemType Directory -Force -Path $Dist | Out-Null
Copy-Item "$Root\target\jw-0.1.0.jar" "$Dist\jw.jar"
Copy-Item "$Root\frontend\dist" "$Dist\frontend" -Recurse

Write-Host "发布产物就绪: $Dist"
Get-ChildItem $Dist | Format-Table Name, Length -AutoSize
