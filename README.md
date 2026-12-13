# 枢签

枢签是一款面向 Android 的多站点签到与余额查看工具，可保存站点配置、执行签到，并集中查看各站点余额。

## 功能

- **今日** 显示已启用站点的签到进度，支持全部签到和批量刷新余额。仅当天明确成功的结果计入进度，待确认、旧记录和停用站点不计入。
- **站点** 支持按名称或域名搜索、按状态筛选、添加站点和调整顺序。点开站点可登录、签到、刷新余额、学习接口、编辑、停用或删除。
- **余额** 按站点显示上次读取的余额与更新时间。点右上角的眼睛图标可同时隐藏列表和站点详情中的金额。
- **设置** 可切换跟随系统、浅色或深色主题，以及导出和恢复 JSON 备份。备份不含登录状态。

## 环境要求

- Android 8.0（API 26）及以上
- Node.js（仅运行自动化回归测试时需要）
- Android 构建工具链：Android 34 平台、Android Build Tools 14、JDK 17，以及 Python

## 运行测试

在项目根目录执行：

    node tests/run-tests.cjs

用 JDK 17 验证当天签到状态、跨日和异常结果的分类：

    javac -encoding UTF-8 -d build/status-tests src/com/checkin/hub/TodayStatus.java tests/TodayStatusTest.java
    java -cp build/status-tests com.checkin.hub.TodayStatusTest

## 构建 APK

构建脚本通过 SHUQIAN_TOOLCHAIN 指定工具链根目录，并从环境变量读取签名配置。请在本机配置以下变量，不要把密钥库、密码或含有秘密的环境文件提交到仓库：

- SHUQIAN_TOOLCHAIN：包含 android-14、jdk-17.0.21.1+2 和 plat/android-34/android.jar 的工具链目录
- SHUQIAN_KEYSTORE：签名密钥库文件路径
- SHUQIAN_KEYSTORE_PASS：密钥库密码
- SHUQIAN_KEY_ALIAS：密钥别名（可选，默认 shuqian）
- SHUQIAN_KEY_PASS：密钥密码（可选，默认使用密钥库密码）
- SHUQIAN_PYTHON：Python 命令（可选，默认 python）

Windows PowerShell：

    $env:SHUQIAN_TOOLCHAIN = 'D:\AndroidToolchain'
    $env:SHUQIAN_KEYSTORE = 'D:\Keys\shuqian.jks'
    $env:SHUQIAN_KEYSTORE_PASS = '从安全位置读取的密码'
    .\build.ps1

也可通过 -OutputDirectory 指定一个尚不存在的输出目录。签名所需的真实密钥不包含在仓库中。

## 版本

最新版本为 **1.9.0**（versionCode 14）。[下载安装包](releases/v1.9.0/shuqian-1.9.0.apk) · [本版说明](releases/v1.9.0/UPDATE-NOTES.md) · [更新日志](CHANGELOG.md)
