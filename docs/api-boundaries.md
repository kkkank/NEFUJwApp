# 教务页面请求与解析边界

各数据页在已登录会话内自身发出的查询请求、参数名与响应字段结构。仅列接口形态，不含个人数据值。

业务查询经 `SameOriginBridge` 在同源页面上下文发起，复用会话 Cookie 与 Referer；教务注销使用同源 POST，WebVPN 认证注销使用共享 `CookieManager` 的 GET。登录表单提交仅限用户本人账号密码，注销仅限用户主动触发，业务写操作接口不在访问范围内。

## 通用约定

- 教务服务器对 JSON 查询返回 `Content-Type: text/html`，按响应正文首字符 `{` / `[` 判别，不依赖 MIME。
- 分页参数为 `pageNum`、`pageSize`，响应含 `count`；每页条数优先取入口页 `layui.table.getOptions` 的 `page.limit`，缺失时按首屏 `data` 长度推导，逐页递增 `pageNum` 直至达到 `count` 或响应为空。
- `SameOriginBridge` 以单一常驻隐藏 WebView 串行执行入口页任务，`onPageFinished` 且入口页自身 XHR/fetch 结束后事件驱动就绪；只读计数在途请求，不改写请求，仅保留 25s 超时保护。
- `AcademicApi` 在入口页读取默认表单值与下拉选项，按页面默认参数发起查询，输出与缓存模型同构的 JSON。入口页未就绪或偶发返回加载页 HTML 时，表单读取与单页查询最多重试 2 次（400ms / 800ms 退避），登录页不重试。

## 数据页请求清单

| 页面 | 入口文档 | 查询接口 | 参数名 | 响应字段 |
|---|---|---|---|---|
| 课表 | `GET /jsxsd/xskb/xskb_list.do` | 无独立 JSON 接口（服务端直出 HTML 表格 `table.qz-weeklyTable`） | `viweType`、`xnxq01id`、`kbjcmsid` | HTML 文档，加载完成后执行只读 DOM 解析脚本 |
| 课表起止周 | 同上 | `GET /jsxsd/xskb/jxzlzc_xnxq_ajax` | `xnxq01id` | 数组 `[{qszc, jszc}]`（起止周） |
| 首页小课表 | `/jsxsd/framework/xsMainV_new_10225.htmlx` | `GET /jsxsd/framework/mainV_index_loadkb.htmlx` | `zc`、`kbjcmsid`、`xnxq01id`、`xswk` | HTML 片段 |
| 考试安排 | `GET /jsxsd/xsks/xsksap_query` | `GET /jsxsd/xsks/xsksap_list` | `pageNum`、`pageSize`、`xnxqid`、`xqlb` | `{msg, code, count, data[]}`；item：`ksxq, kssj, ksjc_text, js_mc, kch, kskcmc, jsxm, zwh, ksccmc, kslxmc, kw0410id, rownum_` |
| 个人成绩 | `GET /jsxsd/kscj/xsgccj_query` | `GET /jsxsd/kscj/xsgccj_list?type=list` | `pageNum`、`pageSize`、`type`、`xnxqid`、`ksxz`、`kcxx`、`sffx` | `{msg, xnxqid, code, param, count, data[]}`；item：`cj0703id, xqmc, kch, kcmc, xf, zxs, khfs, kcsx` |
| 成绩详情 | `GET /jsxsd/framework/xsMainV.htmlx` | `GET /jsxsd/kscj/xsgccj_view?type=list&cj0703id=` | `type`、`cj0703id` | HTML 文档（`.score-item` / `.total-score` / `.note`），加载完成后只读解析 |
| 课程成绩查询 | `GET /jsxsd/kscj/cjcx_frm` | `GET /jsxsd/kscj/cjcx_list?xs0101id=` | `xs0101id`、`pageNum`、`pageSize`、`zytype`、`kksj`、`kcxz`、`kcsx`、`kcmc`、`xsfs` | `{msg, code, count, pjxfjd, jqpjf, jqpjfpm, bxjqpjf, bxjqpjfpm, sspjf, pjxfjdts, sxzxf, sxms, tjsj, isXsckpscj, data[]}`；item：`cj0708id, xnxqid, kch, kc_mc, ksdw, xqmc, xf, zxs, ksfs, kcsx, xqstr, zcj, zcjstr, kz, kcxzmc, xs0101id, jx0404id, jd, ksxz, rownum_` |
| 教学执行计划 | `GET /jsxsd/pyfa/pyfa_query` | `GET /jsxsd/pyfa/pyfa_query?islist=1` | `islist`、`pageNum`、`pageSize`、`kkxq`、`kcxx` | `{msg, code, count, data[]}`；item：`kch, kc_mc, yx_mc, kctxmc, kkxq, xf, zxs, khlb_mc, kclb_mc, sfks, xqstr, kcxz_mc, jx02id, rownum_` |
| 教学执行计划 PDF 页 | `GET /jsxsd/pyfa/pyfapdf_query` | `GET /jsxsd/pyfa/pyfapdf_list` | `pageNum`、`pageSize`、`nj`、`yxid`、`searchFlag` | 分页 JSON 结构 |
| 教室使用情况 | `GET /jsxsd/kbxx/jsjy_query` | `POST /jsxsd/kbxx/jsjy_query2` | `xnxqh, xqbh, jxqbh, jxlbh, jsbh, jslx, bjfh, rnrs, yx, kbjcmsid, selectZc, startdate, enddate, selectXq, selectJc, syjs0601id, typewhere, qsxq, jyms` | 二维数组，格对象含 `column, djdymc, djmc, jc1, jc2, jcb1, jcb2, jcs, jssj, jx0415id, jx0415zbid, kssj, sfxs, sjbz, strPK, xh` |
| 首页通知列表 | `GET /jsxsd/framework/xsMainV_new_10225.htmlx` | 无独立 JSON 接口（服务端直出通知条目，点击入口为 `gotoTzgg(<公告 id>)`） | `t1` | HTML 文档；`#ggtz li[onclick*="gotoTzgg"]` 含 `.left-box`、`.rightBox-title`、`.rightBox-detailtext` |
| 首页通知详情 | 同上 | `GET /jsxsd/framework/main_index_tzgg_new.jsp` | `id` | HTML 文档；`.qz-gonggaoxiangqing` 含 `.header-item-title`、`.header-info-group .info-items`、`.content-item`、`.download-item a[href]` |
| 开课课程信息查询 | `GET /jsxsd/xkgl/kkkcxxQuery` | `GET /jsxsd/xkgl/loadKkkcxxList` | `xnxqid, sknj, skyx, skzy, kkyx, kcxz, kcsx, kcmc, pageNum, pageSize` | `{msg, code, count, data[]}`；item：`jx0404id, xnxq01id, skjs, kch, kcmc, skbj, sksj, skdd, skzc, khfs, xf, xnxqmc, rownum_` |
| 开课课程专业联动 | 同上 | `GET /jsxsd/comm/getZy` | `xx0301id, ksnd` | `{data[], success}`；item：`jx01id, zyh, zymc, zymc2` |

教室联动下拉沿用 `GET /jsxsd/kbxx/jsjy_processAjax` 与 `GET /jsxsd/jsjynew/jsjy_processAjax_new`，由 `ClassroomUsageApi` 按 `requestType` 调用。会话探测沿用 `GET /jsxsd/framework/xsMainV.htmlx`（登录前后同址）。

设置页「注销登录」提交 `POST /jsxsd/xk/LoginToXk?method=exit`（表单字段 `method=exit`），随后清理本地 Cookie 与隐藏通道。WebVPN 线路按「教务注销 → `GET https://cas-443.webvpn.nefu.edu.cn/authserver/logout` → `GET https://webvpn.nefu.edu.cn/users/sign_out`」顺序注销认证平台与门户会话。「重新登录」（我的页、设置页、会话过期提示）不提交教务注销；WebVPN 线路先注销认证平台与门户会话，延迟 800ms 后清理本地会话并进入登录页。

进入应用时 `AutoLoginHelper.checkSession` 用隐藏 WebView 打开当前线路登录入口探测，6s 内判断已登录/未登录；已处于教务主页则复用会话，出现认证页或教务登录页才按设置触发后台自动登录。探测不提交账号密码。

## 教务线路与 WebVPN 两步登录

- 设置项 `webvpn_route` 默认关闭（直连 `https://jwxt.nefu.edu.cn`）；开启后 `WebLoader.BASE_URL` 切换为 `https://jwxt-443.webvpn.nefu.edu.cn`。`SameOriginBridge` 入口页、`AcademicApi` 查询地址、应用内 WebView、公告附件与课表导出下载均取当前 `BASE_URL`。
- 后台自动登录仅在超时或网络异常（非账号密码明确错误）时自动切换一次线路；切换后设置落盘并重建隐藏通道，原线路会话状态作废。
- WebVPN 登录链：
  1. 访问 `https://jwxt-443.webvpn.nefu.edu.cn/jsxsd/framework/xsMainV.htmlx` → `302` 至 `https://webvpn.nefu.edu.cn/vpn_key/update?origin=...` → `302 /users/sign_in` → `302 /users/auth/cas` → `302 https://cas-443.webvpn.nefu.edu.cn/cas/login?service=...` → `302 /authserver/login?service=...`。
  2. 统一身份认证：表单 `#pwdFromId` 提交 `POST /authserver/login`；`#username` 填账号，只读密码框 `#password` 由页面 `encryptPassword(明文, #pwdEncryptSalt)` 加密后写入 `#saltPassword`（`name=password`），隐藏字段 `cllt=userNameLogin`。`LoginScripts.buildPortalSubmitJs` 填值、调用页面加密函数并提交该表单。
  3. 认证回调 `https://webvpn.nefu.edu.cn/users/auth/cas/callback` 跳回教务目标页，出现教务登录页（`#userAccount` / `#userPassword`）。
  4. 教务登录：`LoginScripts.buildJwxtSubmitJs` 填表并调用 `submitForm1()` 或点击 `#dl`，进入教务主页。
- 页面类型由 `LoginScripts.PROBE_JS` 探测：认证页（`#pwdFromId` + 加密脚本就绪）、教务登录页（`#userAccount/#userPassword`）、已登录主页（`#person` / `#searchFrom` / `frame_main`），并读取 `document.readyState` 与页面标题。
- `SameOriginBridge.isLoginPageHtml` 将教务登录页与认证页判定为会话失效；服务端错误页不判掉线。
- `AutoLoginHelper` 整体超时 110s、单步 30s。认证页等待 `readyState === 'complete'`（最多 3s 兜底）再提交；探测回调卡住 6s 重载入口一次；提交后出现网络错误页时重建隐藏 WebView 重试（最多 2 次）；停留在门户页超过 8s 或提交认证后 8s 未跳转时重进教务入口（门户最多 2 次、认证后 1 次），回跳后再次出现认证表单可补交一次。
- WebVPN 认证域由 WebView 原生加载；教务代理域主框架 GET 最多手动跟随 12 跳重定向并逐跳同步 Cookie。

## 安全边界

- 主机范围：业务请求仅指向当前线路教务主机；WebVPN 认证域白名单为 `webvpn.nefu.edu.cn`、`cas-443.webvpn.nefu.edu.cn`、`cas.webvpn.nefu.edu.cn`、`authserver-443.webvpn.nefu.edu.cn`、`cas.nefu.edu.cn`、`authserver.nefu.edu.cn`，其余主机不参与同源通道与认证注销。
- 同源通道的 `entry` 与请求路径限定在当前线路 `BASE_URL` 内，不向第三方域携带会话 Cookie。
- 表单提交仅限登录与用户主动确认的注销；选课、报名、预约、申报等写操作接口不接入。
- 账号密码加密存储于应用私有目录；Cookie 仅由 WebView、同源通道与认证注销复用，注销或线路切换即清理。
- 个人信息仅驻留内存、不落盘、不上传；日志保存在应用私有目录。

## 缓存模型对齐

仅课表与考试安排保留本地缓存与进程内首次自动后台刷新；个人成绩、课程成绩查询、教学执行计划、开课课程信息查询与个人信息按需实时请求，不持久化缓存。

| 缓存键 | 数据来源 | 结构复用点 |
|---|---|---|
| `tt_cache` | `xskb_list.do`（HTML） | `AppViewModel.parseTimetable`；无 JSON 通道，页面加载完成后只读解析 DOM |
| `exam_cache` | `xsksap_list` | `AppViewModel.parseExam`；`headers`、`rows` 与 `complete` 标记 |
| 个人成绩（不缓存） | `xsgccj_list?type=list` | `AppViewModel.loadGrades` 的 `baseKeys` 与详情 id 列表 |
| 课程成绩查询（不缓存） | `cjcx_list?xs0101id=` | `AppViewModel.parseCourseScore`；15 列、四项统计与详情标识 |
| 教学执行计划（不缓存） | `pyfa_query?islist=1` | `AppViewModel.parseTrainingPlan`；10 列与学分学时汇总 |
| 个人信息（不缓存） | `GET /jsxsd/grxx/xsxx` | `ParseScripts.STUDENT_PROFILE_JS` 只读 DOM 解析；仅驻留内存，不落盘 |
| 开课课程信息查询（不缓存） | `loadKkkcxxList` | `CourseOfferingScreen`；11 列与专业联动筛选 |
| 教室矩阵 | `jsjy_query2` | `ClassroomUsageApi.parseMatrixResult`，不持久化 |
| 通知列表与详情（不缓存） | `xsMainV_new_10225.htmlx` / `main_index_tzgg_new.jsp` | `ParseScripts.NOTICE_LIST_JS`、`ParseScripts.NOTICE_DETAIL_JS` 只读 DOM 解析 |

## 字段差异

- 课表无独立 JSON 查询接口；成绩详情 `xsgccj_view`、课程成绩分项 `pscj_list.do` 仍为 HTML，保留 WebView/只读 DOM 解析。
- 考试 `zkzh`、课程成绩 `bcxq / cjbs / txklb` 在采样响应中未出现，按固定列位输出空值以保持表头对齐。
- 界面偏好接口 `POST /jsxsd/comm/findUsercolor` 不属于业务数据通道，通用层不复用。

## 扩展页面请求清单（待接入）

以下为第二轮被动监听采集到的页面自身只读查询；采样期间无写操作、无表单提交。所有请求均为 GET，参数与响应仅列名称与结构，不含任何个人数据值。

| 页面 | 入口文档 | 查询接口 | 参数名 | 响应字段 |
|---|---|---|---|---|
| 已收公告 | `GET /jsxsd/framework/xsMainV.htmlx` | `GET /jsxsd/ggly/ysgg_query` | 无 | HTML 文档（当前会话返回未开通提示页） |
| 学生选课结果 | `GET /jsxsd/xkgl/xsxkjgcx` | `GET /jsxsd/xkgl/loadXsxkjgList` | `lx`、`type`、`xnxqid`、`pageNum`、`pageSize` | `{msg, code, count, data[]}`；item：`kc_mc, kch, xm, zxs, xf, kclb_mc, kcxz_mc, ktmc, yx_mc, sksj, skdd, jx02id, jx0501id, ksfs, xkfsmc, xkfs` |
| 单独考试 | `GET /jsxsd/xsks/zdds_query_10225` | 无 XHR（列表与详情均为文档跳转） | `jg0101id`（详情） | HTML 文档 `/jsxsd/xsks/xs/zdds_info`；照片 `GET /jsxsd/xsks/jszpLoad` |
| 等级考试 | `GET /jsxsd/xsdjks/xsdjks_list` | `GET /jsxsd/xsdjks/xsdjks_list` | `type`、`pageNum`、`pageSize` | `{msg, code, count, data[]}`（采样时 `data` 为空） |
| 成绩认定 | `GET /jsxsd/kscj/cjrd_list` | `GET /jsxsd/kscj/cjrd_list` | `reqType`、`pageNum`、`pageSize` | `{msg, code, count, data[]}`（采样时 `data` 为空） |
| 补考报名查询 | `GET /jsxsd/kscj/bkbm_query` | `GET /jsxsd/kscj/bkbm_query` | `type`、`xnxqid`、`pageNum`、`pageSize` | HTML 片段（非 JSON）；仅查询，回避报名提交接口 |
| 重修报名选课 | `GET /jsxsd/kscj/cxbmxk_query` | `GET /jsxsd/kscj/cxbmxk_query1` | `pageNum`、`pageSize` | `{msg, code, count, shxq, kfyw, data[]}`（采样时 `data` 为空） |
| 学分审核申报 | `GET /jsxsd/pyfa/cxxfsb_query` | `GET /jsxsd/pyfa/cxxfsb_list` | `pageNum`、`pageSize` | `{msg, code, count, data[]}`（采样时 `data` 为空） |
| 实验预约课程 | `GET /jsxsd/syjx/syyy_find.do` | `GET /jsxsd/syjx/findSyYyKc.do` | `xnxq`、`pageNum`、`pageSize` | `{msg, warm, code, count}`（采样时无 `data`） |

扩展页面中返回空 `data` 的接口需在本人有对应记录时补采行字段结构；报名、预约、申报类页面仅接入只读查询，不触碰任何提交接口。
