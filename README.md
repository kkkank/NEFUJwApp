<p align="center">
  <img src="ic_launcher-playstore.png" alt="NEFUJwApp 应用图标" width="120">
</p>

# NEFUJwApp（林大教务）

面向东北林业大学教务系统（`jwxt.nefu.edu.cn`）的 Android 客户端。以 Jetpack Compose 构建界面，通过 WebView 读取教务页面数据并缓存到本地，提供课表、考试与成绩的快捷访问，以及桌面小组件。

## 功能

- **课表**：周视图展示课程、节次与教室，支持按周切换、导出课表文件、创建桌面小组件。
- **考试与成绩**：考试安排与课程成绩查询，优先展示本地缓存，后台刷新；考试可写入系统日历。
- **工具页**：在应用内访问完整网页版教务系统，并提供成绩查询、培养方案、选课中心、教室使用情况等入口。
- **自动登录**：保存账号后可在启动时静默登录；账号密码使用 AndroidKeyStore 密钥经 AES-GCM 加密后存储。
- **桌面小组件**：显示临近课程（课程名、日期、节次、教室、教师）。
- **设置**：自动登录开关、主题色切换、账号管理、项目信息与版本查看。
- **更新检测**：启动时静默检查 GitHub Release，发现新版本时提示前往下载。

## 更新记录

### v2.1.1

- 修复考试节次解析：支持 `050607节` 等三节及以上连写格式，考试可正确加入课表对应周次与节次。

### v2.1

- 课表支持本机新增、编辑、删除课程；删除课程与恢复教务原始课表均需二次确认。
- 设置中可开启“考试加入课表”；考试与本地课程分别以橙色、蓝色圆点标记。本机改动不会修改教务系统数据。
- 首页顶栏精简为添加、刷新与更多菜单；详情与编辑弹窗按钮右对齐。
- 桌面小组件默认使用最小尺寸，按可用空间显示更多行，配色跟随应用主题与系统明暗。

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

## 技术路径说明

本应用为第三方个人开发的学习交流作品，与学校及教务系统官方无隶属关系。其技术实现不涉及非法访问：

- 所有教务数据均由 Android WebView 正常加载用户本人已登录的教务页面，再通过页面内脚本读取当前 DOM 中页面本身已呈现的信息；所用账号为使用者本人自行输入，不绕过登录鉴权。
- 不构造登录请求、不伪造接口参数、不访问需要额外权限的接口，不使用抓包、注入越权参数或绕过服务端校验等手段。
- 应用内"网页版教务系统"等工具入口以 WebView 展示教务官方页面，用户行为受教务系统自身权限体系约束。
- 更新检测仅访问公开 GitHub Releases 接口以比对版本号，不涉及任何教务数据。

## 数据说明

- 教务数据相关通信仅指向学校教务域名 `jwxt.nefu.edu.cn`；另有版本检测访问公开 GitHub API。不接入第三方统计、分析或广告服务。
- 课表、考试、成绩数据缓存在应用私有目录；账号密码加密存储，不写入明文。
- 本项目不上传、不共享用户隐私数据；使用产生的后果由使用者自行承担。
