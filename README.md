# 航大通

面向中国民航大学学生的第三方 Android 校园助手。使用 Kotlin、Jetpack Compose 和 Material 3，提供教务查询、宿舍电费、校园卡、校园网、场馆预约、班车预约和失物招领。

本项目源自 DE3PDARKFANTASY 及贡献者开发的「航大校园」，应用界面从原项目的 Capacitor WebView 迁移到原生 Compose。 [航大校园 · 中国民航大学校园助手](https://github.com/DE3PDARKFANTASY/cauc-campus-assistant)

## 功能

| 功能 | 说明 |
| --- | --- |
| 本科教务 | 个人资料、周课表、考试安排、成绩和空教室。空教室可按东丽或宁河校区、周次、星期和节次查询。首页可显示今日课程和近期考试。 |
| 研究生教务 | 在「我的」查看姓名、学院和导师等信息，按学期和周次查看课表，按学期查询考试课程、考试时间、教室和座区，查看及按学期筛选个人成绩、获取学分和考试情况，支持将所选学期或全部成绩导出为 Excel 文件。首页可显示今日课程和近期考试。 |
| 宿舍电费 | 查询东丽校区照明和空调分表、宁河校区电费账户余额。 |
| 校园卡 | 查询余额、本月收支、消费流水，支持挂失。 |
| 校园网 | 校园网认证和注销、本月流量、校园网余额、在线设备管理和上网记录。首页优先展示剩余流量，流量耗尽后自动展示校园网余额。 |
| 场馆预约 | 按校区和日期查看羽毛球、健身房场次，支持快速切换今天和明天。选中场次后可在底部立即预约或按北京时间定时预约。可查看和取消订单、出示入场码，也可开启预约通知并添加到系统日历。 |
| 班车预约 | 按日期和线路查看通勤班次、余座及公告，确认后提交免费班次预约。 |
| 失物招领 | 分页查看拾获的校园卡记录和领取地点，可按姓名、卡号或学工号查询。 |
| 首页与外观 | 自定义首页卡片和常用服务的显示顺序，切换配色和深色模式。校园卡余额在首页默认遮挡。 |

## 开始使用

- 首次使用时需阅读并同意第三方工具使用须知；不同意将退出应用。
- 登录时选择「本科生」或「研究生」，用学号和学校统一身份认证密码登录。
- 本科课表可设置开学日期，首页据此计算当前周和今日课程。
- 勾选「记住密码」后，密码由 Android Keystore 保护并保存在设备上。预约电话按账号加密保存。

## 构建与测试

应用最低支持 Android 6.0（API 23）。构建需 JDK 21 和 Android SDK Platform 37，项目自带 Gradle Wrapper。

在 Android Studio 中打开仓库根目录，完成 Gradle 同步后运行 `app`。也可在仓库根目录执行下列命令。

Windows PowerShell

```powershell
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug
```

macOS / Linux

```bash
sh ./gradlew :app:assembleDebug
sh ./gradlew :app:testDebugUnitTest :app:lintDebug
```

调试 APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。连接 Android 设备或启动模拟器后，可用 Gradle Wrapper 执行 `:app:connectedDebugAndroidTest` 运行界面测试。

## 使用说明

- 部分服务需通过校园网或学校 WebVPN 访问。查询结果和预约状态以学校系统为准。
- 本科校历和教学评价通过系统浏览器打开对应页面。应用不提供支付或充值入口。
- 定时预约使用北京时间。系统要求时需授权「闹钟和提醒」，通知和日历可按需授权。

## 许可

本项目遵循 GNU GPL v3.0 协议。
