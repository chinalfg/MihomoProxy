# Mihomo Proxy

Android 完整 VPN 版代理客户端。应用内嵌控制面板与唯一预置内核 **Dance RS+Smart+钉钉直连**（基于 [chinalfg/dance-rs](https://github.com/chinalfg/dance-rs) v0.5.17），通过 `VpnService` 接管整机 TCP/UDP 流量，无需 root。

界面为移动端卡片式仪表盘：首页双列统计卡片（运行模式、流量统计、网络速度、内存、活跃连接、网络检测、启动时间、通用流量与自定义 Host）、代理页节点分组、底部四页签（首页 / 代理 / 订阅 / 设置），支持深色模式与主题定制。

## 亮点

- **内置 Sub-Store**：首页快捷入口「Sub-Store」直接打开应用内嵌的 Sub-Store 订阅管理页，不用跳出 App 就能整理、转换和分享订阅。
- **流量监控**：内置中国联通套餐流量查询与可拖动**流量悬浮窗**，随时查看已用通用 / 定向流量，不用切到联通 App。
- **轻量 Smart + 钉钉直连**：预置内核支持按延迟、抖动与成功率自动选点，失败退避并换点重试；HTTP 出站支持 `With-At` 钉钉直连，TUN 启用 RFC 9438 CUBIC 拥塞控制。
- **精确分流与 UDP 代理**：内置 GeoLite2-Country 数据库，按国家码精确匹配 GEOIP 规则；UDP 可经 SOCKS5、Shadowsocks、VLESS、WireGuard 出站中继。
- **单内核、可导入**：预置内核打包在 APK 内，首次使用自动解压，无需联网；也可导入 Clash / Mihomo 兼容的 arm64 内核，在内核管理里切换、删除。

## 下载

前往 [Releases](https://github.com/chinalfg/mihomobox/releases/latest) 下载最新 APK：

| 文件 | 说明 |
|---|---|
| `MihomoProxy-0.5.32-b78-android-arm64.apk` | Android arm64-v8a 完整 VPN 版（Android 8.0+），签名与正式版一致，可直接覆盖安装 |

> **国内下载提示**：GitHub 的下载域名 `release-assets.githubusercontent.com` 在国内常超时（`ERR_TIMED_OUT`）。可改用加速镜像（在原下载地址前加镜像前缀）：
>
> - 镜像一：`https://ghproxy.net/https://github.com/chinalfg/mihomobox/releases/download/v0.5.32-b78/MihomoProxy-0.5.32-b78-android-arm64.apk`
> - 镜像二：`https://gh-proxy.com/https://github.com/chinalfg/mihomobox/releases/download/v0.5.32-b78/MihomoProxy-0.5.32-b78-android-arm64.apk`
>
> 也可下载 [SHA256SUMS.txt](https://github.com/chinalfg/mihomobox/releases/download/v0.5.32-b78/SHA256SUMS.txt)，核对 APK 的 SHA256 为 `03bd1e1932dc1713809b8fde8bd94b08f45b0a34a6084870e01adc4de7393a70`。镜像为第三方代理，若失效可换用另一个或稍后重试。

## 功能

### 首页

顶部「运行模式」卡片显示 TUN / 模式标签、规则 / 全局 / 直连分段开关、运行状态与内核版本，右侧一键重启与启停；下方双列卡片依次为：

- **流量统计**：环形图与累计下载 / 上传；**网络速度**：实时上下行与速度曲线；
- **内存信息**：内存占用、CPU 与 PID；**活跃连接**：当前连接数，点开看实时会话；
- **网络检测**：直连 / 代理出口 IP 与位置，可手动刷新；
- **启动时间**：运行时长居中显示，下方为模式与 TUN 栈标签；
- **通用流量**：已用流量与总量 / 剩余（来源按优先级为手动设置、订阅响应头 `subscription-userinfo`、内核 Provider 的 `subscriptionInfo`），点击进入设置中的「流量与 Host」；
- **自定义 Host**：显示当前 Host 与启用状态，点击进入设置中的「流量与 Host」。

底部快捷入口提供 **流量监控 / 内核管理 / Sub-Store / 日志**。设置页「流量与 Host」中可展开查看流量配额进度条与到期时间、编辑或开关自定义 Host（同步 TLS SNI）、调整内存优化策略；「实时会话」按流量列出链接、命中规则、DNS 模式与链路，点开看详情，可复制链接、关闭单个会话。

### 内置 Sub-Store

首页快捷入口点「Sub-Store」直接进入应用内嵌的 Sub-Store 页面，用于订阅管理与转换，无需跳出 App。

### 流量监控

首页快捷入口点「流量监控」进入中国联通套餐流量查询：

- 支持手机号 + 短信验证码通过 `get-cookie.mxzu.net` 在线登录换取 Cookie，也支持手动填写联通 App 的 AppID 与 `token_online`（凭据仅保存在本机）；
- 显示已用通用 / 定向流量，并对比上次与首次查询的用量；Cookie 失效会自动重新登录；
- **流量悬浮窗**：可配置字体大小、显示模板、边距 / 圆角、背景与字体颜色、查询间隔，启动后在其他界面显示一个可拖动的悬浮窗实时显示套餐流量（需授予「显示在其他应用上层」权限）。

### 代理

每个代理组一张折叠卡，标题显示当前节点与延迟，展开为节点网格；组内点击切换，支持节点测速（延迟分色）与筛选标签，折叠状态自动记忆。右上角「自定义」菜单（FlClash 风格）可调整风格（卡片 / 列表）、排序（默认 / 延迟 / 名称）、布局（双列 / 单列）、尺寸（小 / 标准 / 大）、图标样式（显示 / 隐藏）和隐藏超时代理，设置自动保存；支持 `Smart` 策略组。

### 订阅与配置资源

订阅导入为 FlClash 风格：右上角 `+` 或「导入订阅」提供**从文件导入**（`.yaml/.yml/.txt/.conf`）、**从链接导入**（支持多行批量订阅链接）、**从剪贴板导入**（自动识别链接或 YAML）和**新建空白配置**；每个订阅可启用、更新、在线编辑 YAML、进入「覆写 / 脚本」、删除，支持 `subscription-userinfo` 流量信息。

配置页右上角「配置资源」可添加附加规则、JS 脚本、自定义节点 / 代理组、规则集、筛选标签和图标集，保存后作为覆盖层合并进生效配置（不改写订阅原文）。**覆写脚本为 FlClash 风格**：支持直接上传 `.js` 文件（完整保留缩进与换行，避免复制粘贴格式错乱）、从 URL 导入并同步远程脚本、启用开关与顺序调整、编辑器内「从文件读取」；「扩展 → 扩展脚本」里也可一键导入文件并启用。长按配置卡片（桌面端右键）弹出菜单：编辑（改名 / 改订阅链接 / 编辑 YAML）、扩展（脚本与附加规则）、同步（更新订阅）、更多（设为当前、编辑 YAML、复制订阅链接、配置详情）、删除。「扩展」页可切换扩展脚本、前往配置脚本、添加快捷规则预设（屏蔽 QUIC / STUN / DoT、防回环、局域网直连等），并为单个配置开关全局规则。

### 内核管理

首页「内核」按钮打开内核管理弹窗：当前内核、内核列表、导入按钮与内核更新。预置的 **Dance RS+Smart+钉钉直连** 随 App 打包，首次启动自动解压；也可导入 arm64 ELF 内核（支持直接选官方 `.gz` / `.zip` 压缩包，自动解压），运行时通过系统 `linker64` 加载以绕过 Android 10+ 的 W^X 执行限制；切换内核时若正在运行会自动重启生效。升级 App 时预置内核会按校验值自动替换本机缓存。

### 设置与主题

右上角设置图标进入，包含规则 / 日志 / 运行参数 / 主题 / 关于折叠卡；实时日志、内核启停与运行参数可改，可检查内核更新（见 GitHub Actions）。

「内存优化」可选均衡（GC 70%、软上限 224 MB）/ 省内存（GC 40%、软上限 160 MB、每 2 分钟回收）/ 关闭，支持一键立即释放内存；退到后台或系统内存紧张时自动归还空闲页，主页轮询降为 2 秒。

「主题」页参考 FlClash：主题模式（自动 / 浅色 / 深色）、10 种主题色彩、纯黑模式（OLED）、文本缩放（小 / 标准 / 大），设置自动保存并即时生效。

## Android 实现

`android/` 下为原生 Android 客户端：App 进程内运行 Go 封装的本地服务（`127.0.0.1:18080`，提供 `/api/*` 与网页界面），预置 Dance RS 内核作为独立进程运行，通过 `VpnService` 建立 TUN 并交给内核接管；内核使用 smoltcp 用户态 TCP/IP 栈（支持 IPv4/IPv6、CUBIC 拥塞控制），配置从 `tun.file-descriptor` 接管 fd，控制接口带 `secret` Bearer 鉴权。详见 [android/README.md](android/README.md)。

## 源码运行（控制面板）

控制面板后端也可用 Python 直接跑：

```bash
pip install fastapi uvicorn requests pyyaml quickjs
cp config.example.yaml config.yaml
python3 server.py
```

浏览器打开 <http://127.0.0.1:18080>。数据默认存放在项目目录的 `config/` 与 `profiles/`；可通过 `MIHOMO_CONSOLE_PORT` 修改监听端口，`MIHOMO_BOX_DATA` 指定数据目录，`MIHOMO_BOX_BIN` 指定内核可执行文件路径。

## 打包

Android 打包流程：编译 `dance-rs` arm64 release 二进制并 `gzip -9` 存入 `android/mobilebox-go/preset/dance-rs.gz`，同步 `android/mobilebox-go/` 到 mihomo 源码树并用 `gomobile bind` 生成 AAR，最后在 `android/` 下 `gradle assembleRelease`。完整命令见 [android/README.md](android/README.md#构建)。

## 许可证

MIT
