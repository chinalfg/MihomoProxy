# Mihomo Proxy

基于 [jieluojun/mihomo](https://github.com/jieluojun/mihomo)（alpha-smart，eBPF 增强版内核）的轻量控制面板，
提供 Android 完整 VPN 版与 Linux 桌面版，同一套界面。

界面为移动端风格：深紫渐变 hero 大卡（当前节点、实时速度曲线、电源开关）、
代理模式分段开关、全站竖版折叠卡片、深色悬浮底栏（主页 / 代理 / 配置 / 流量监控），
支持深色模式，桌面浏览器打开时居中显示。

## 下载

前往 [Releases](https://github.com/chinalfg/mihomobox/releases/latest) 下载：

| 文件 | 说明 |
|---|---|
| `MihomoBox-0.1.0-x86_64.AppImage` | Linux x86_64 桌面应用，`chmod +x` 后直接运行 |
| `mihomo-box-0.1.0-linux-x64.tar.gz` | Linux 免安装版，解压后执行 `./mihomobox` |
| `MihomoBox-0.4.9-android-arm64.apk` | Android（arm64，需 Android 8.0+）完整 VPN 版 |
| `mihomobox-0.1.0-source.tar.gz` | 源码包 |

运行后会自动启动 mihomo 内核并打开 <http://127.0.0.1:18080>；
数据保存在 `~/.config/mihomo-box`，升级不会丢失。端口可用 `MIHOMO_BOX_PORT=18081` 修改。

## 功能

- **主页**：hero 大卡显示当前节点、内核版本（alpha-smart 内核 + 版本号）、运行状态与时长、
  状态旁「内核」按钮可管理内核：列表内置预置内核「Mihomo Smart + eBPF + 钉钉直连」（打包在 APK 内，首次使用时自动解压，无需联网）；也可导入 mihomo / Clash.Meta 兼容的 arm64 内核文件（ELF 可执行文件，可直接选官方 .gz / .zip 压缩包，自动解压），启动时通过系统 linker64 加载以绕过 Android 10+ 的 W^X 执行限制，
  在「内置内核」与已导入内核之间随时切换，正在运行时自动重启生效，可删除已导入的内核。
  实时上下行速度与速度曲线、累计流量、PID / CPU / 内存、混合端口，电源按钮启停内核；
  代理模式分段开关（规则 / 全局 / 直连）一键切换；
  出口 / 通用流量 / 实时会话三张折叠卡（状态自动记忆）：
  国内 / 国外出口 IP 与位置，通用流量配额（进度条、剩余、到期），
  实时会话按流量列出链接、命中规则、DNS 模式与链路，点开看详情，可复制链接、关闭单个会话。
- **代理**：每个代理组一张折叠卡，标题显示当前节点与延迟，展开为节点网格，
  组内节点点击切换，支持节点测速（延迟分色）与筛选标签，折叠状态自动记忆。
  右上角「自定义」菜单（FlClash 风格）可调整风格（卡片 / 列表）、排序（默认 / 延迟 / 名称）、
  布局（双列 / 单列）、尺寸（小 / 标准 / 大）、图标样式（显示 / 隐藏）和隐藏超时代理，设置自动保存；
  节点名最多显示两行，长名称不再被裁掉。
- **配置**：导入订阅链接或 YAML，启用、更新订阅、在线编辑 YAML、删除；支持 `subscription-userinfo` 流量信息。
  配置页右上角「配置资源」可添加附加规则、JS 脚本、自定义节点 / 代理组、规则集、筛选标签和图标集，
  保存后作为覆盖层合并进生效配置（不改写订阅原文）。
  长按配置卡片（桌面端右键）弹出菜单：编辑（改名 / 改订阅链接 / 编辑 YAML）、扩展（脚本与附加规则）、
  同步（更新订阅）、更多（设为当前、编辑 YAML、复制订阅链接、配置详情）、删除。
  「扩展」页可切换扩展脚本、前往配置脚本、添加快捷规则预设（屏蔽 QUIC / STUN / DoT、防回环、局域网直连等），
  并进入「控制全局附加规则」为单个配置开关全局规则。
- **工具**（右上角设置图标进入）：规则 / 日志 / 运行参数 / 主题 / 关于折叠卡；实时日志，内核启停与运行参数可改，
  设置页可选 TUN 栈（gVisor / Mips，Mips 为内核默认高性能栈，切换后自动重启内核生效），
  设置里可检查内核更新（跟随上游 jieluojun/mihomo 自动打包发版，见 GitHub Actions）。
  「内存优化」可选均衡（GC 70%、软上限 224 MB）/ 省内存（GC 40%、软上限 160 MB、每 2 分钟回收）/ 关闭，
  支持一键立即释放内存；退到后台或系统内存紧张时自动归还空闲页。主页轮询降为 2 秒。
  「主题」页参考 FlClash：主题模式（自动 / 浅色 / 深色）、10 种主题色彩、纯黑模式（OLED）、
  文本缩放（小 / 标准 / 大），设置自动保存并即时生效。
- **流量监控**（底部页签）：可查询中国联通套餐流量：支持用手机号 + 短信验证码通过 get-cookie.mxzu.net 在线登录换取 Cookie，
  也支持手动填写联通 App 的 AppID 与 token_online（凭据仅保存在本机）；查询后显示已用通用 / 定向流量，
  并对比上次与首次查询的用量；Cookie 失效自动重新登录。
  另提供**流量悬浮窗**：可配置字体大小、显示模板、边距 / 圆角、背景 / 字体颜色与查询间隔，
  启动后在其他界面显示一个可拖动的悬浮窗实时显示套餐流量（需授予「显示在其他应用上层」权限）。
- **订阅**：内置 Sub-Store 页签，直接管理订阅。

## 运行（源码方式）

需要 Python 3.10+（`quickjs` 为可选依赖，用于执行配置资源里的 JS 脚本）。

```bash
pip install fastapi uvicorn requests pyyaml quickjs
mkdir -p bin
# 将编译好的 mihomo 可执行文件放到 bin/mihomo
cp /path/to/mihomo bin/mihomo
cp config.example.yaml config.yaml
python3 server.py
```

浏览器打开 <http://127.0.0.1:18080>。

说明：

- 数据默认存放在项目目录的 `config/` 与 `profiles/`。
- 可通过环境变量 `MIHOMO_CONSOLE_PORT` 修改监听端口，`MIHOMO_BOX_DATA` 指定数据目录，
  `MIHOMO_BOX_BIN` 指定内核可执行文件路径。

## 通用流量配额来源

按优先级：

1. 手动设置（主页「通用流量」卡片右上角铅笔按钮）。
2. 订阅响应头 `subscription-userinfo`（导入/更新订阅时解析，或点刷新仅重取响应头）。
3. 内核 Provider 的 `subscriptionInfo`（配置使用 `proxy-providers` 时）。

## 打包

使用 PyInstaller 将后端打成单文件，再与 mihomo 内核、启动脚本组合：

```bash
pip install pyinstaller
python -m PyInstaller --noconfirm --clean --onefile --name mihomobox-server \
  --add-data "web:web" --add-data "config.example.yaml:seed/config.yaml" server.py
```

具体打包脚本见 `scripts/build_app.sh`；AppImage 使用 `appimagetool` 构建。

## Android 完整 VPN 版

`android/` 下是原生 Android 客户端：App 进程内运行 Go 封装的 mihomo 内核与同一套网页界面，
通过 `VpnService` 建立 TUN 接管整机流量（gVisor 栈），详见 [android/README.md](android/README.md)。

## 许可证

MIT
