# NEFUJwApp（林大教务）

面向东北林业大学教务系统（`jwxt.nefu.edu.cn`）的 Android 客户端。以 Jetpack Compose 构建界面，通过 WebView 读取教务页面数据并缓存到本地，提供课表、考试与成绩的快捷访问，以及桌面小组件。

## 功能

- **课表**：周视图展示课程、节次与教室，支持按周切换、导出课表文件、创建桌面小组件。
- **考试与成绩**：考试安排与课程成绩查询，优先展示本地缓存，后台刷新；考试可写入系统日历。
- **工具页**：在应用内访问完整网页版教务系统，并提供成绩查询、培养方案、选课中心、教室使用情况等入口。
- **自动登录**：保存账号后可在启动时静默登录；账号密码使用 AndroidKeyStore 密钥经 AES-GCM 加密后存储。
- **桌面小组件**：显示临近课程（课程名、日期、节次、教室、教师）。
- **设置**：自动登录开关、主题色切换、账号管理。

## 技术栈

- Kotlin、Jetpack Compose（Material 3）
- Android WebView + CookieManager：页面加载与数据提取由 WebView 完成，脚本仅从 DOM 读取数据
- SharedPreferences：本地缓存与状态持久化；RemoteViews：桌面小组件
- AndroidKeyStore + AES-256-GCM：凭证加密
- Gradle Kotlin DSL，AGP + Kotlin 插件

## 构建

环境要求：JDK 17、Android SDK（compileSdk 36）、Gradle 8.x。

```bash
gradle assembleDebug     # 调试包
gradle assembleRelease   # 签名发布包
```

Release 签名通过 `gradle.properties` 中的以下属性提供，不在仓库内保存密钥：

```
NEFUJW_RELEASE_STORE_FILE
NEFUJW_RELEASE_STORE_PASSWORD
NEFUJW_RELEASE_KEY_ALIAS
NEFUJW_RELEASE_KEY_PASSWORD
```

## 数据说明

- 应用仅与学校教务域名 `jwxt.nefu.edu.cn` 通信，不接入第三方统计、分析或广告服务。
- 课表、考试、成绩数据缓存在应用私有目录；账号密码加密存储，不写入明文。
- 本项目为个人使用的非官方客户端，与学校教务系统无隶属关系。
