# 枢签

枢签是一款面向 Android 的多站点签到与余额查看工具，可保存站点配置、执行签到，并集中查看各站点余额。

## 功能

- 管理多个签到站点及站点访问配置
- 按站点引擎调用签到和余额接口，也支持学习自定义接口
- 快速查看和搜索已保存的余额
- 调整站点显示顺序

## 环境要求

- Android 8.0（API 26）及以上
- Node.js（仅运行自动化回归测试时需要）
- Android 构建工具链：Android 34 平台、Android Build Tools 14、JDK 17，以及 Python

## 运行测试

在项目根目录执行：

    node tests/run-tests.cjs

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

当前源码对应 **1.8.2**（versionCode 13）。变更记录见 CHANGELOG.md，已构建 APK 位于 releases/v1.8.2。
