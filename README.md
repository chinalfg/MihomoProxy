# Mihomo Box

基于 [jieluojun/mihomo](https://github.com/jieluojun/mihomo)（Alpha，eBPF 增强版内核）的轻量控制面板。
界面仿照 Mihomo Box 移动端风格：圆角卡片、底部四栏导航、支持深色模式，桌面浏览器打开时居中显示。

![主页](docs/screenshot-home.png)

## 下载

前往 [Releases](https://github.com/chinalfg/mihomobox/releases/latest) 下载：

| 文件 | 说明 |
|---|---|
| `MihomoBox-0.1.0-x86_64.AppImage` | Linux x86_64 桌面应用，`chmod +x` 后直接运行 |
| `mihomo-box-0.1.0-linux-x64.tar.gz` | Linux 免安装版，解压后执行 `./mihomobox` |
| `MihomoBox-0.3.1-android-arm64.apk` | Android（arm64，需 Android 8.0+）完整 VPN 版 |
| `mihomobox-0.1.0-source.tar.gz` | 源码包 |

运行后会自动启动 mihomo 内核并打开 <http://127.0.0.1:18080>；
数据保存在 `~/.config/mihomo-box`，升级不会丢失。端口可用 `MIHOMO_BOX_PORT=18081` 修改。

## 功能

- **主页**：内核运行状态、PID / CPU / 内存、运行时长、混合端口、代理模式，
  实时上下行速度与累计流量，国内 / 国外出口 IP 与位置，通用流量配额（进度条、剩余、到期）。
- **代理**：规则 / 全局 / 直连模式切换，代理组默认折叠，点击组头展开 / 收起（同 FlClash，展开状态自动记忆），
  组内节点点击切换，支持节点测速（延迟分色）与筛选标签。
- **配置**：导入订阅链接或 YAML，启用、更新订阅、在线编辑 YAML、删除；支持 `subscription-userinfo` 流量信息。
  配置页右上角「配置资源」可添加附加规则、JS 脚本、自定义节点 / 代理组、规则集、筛选标签和图标集，
  保存后作为覆盖层合并进生效配置（不改写订阅原文）。
  长按配置卡片（桌面端右键）弹出菜单：编辑（改名 / 改订阅链接 / 编辑 YAML）、扩展（脚本与附加规则）、
  同步（更新订阅）、更多（设为当前、编辑 YAML、复制订阅链接、配置详情）、删除。
  「扩展」页可切换扩展脚本、前往配置脚本、添加快捷规则预设（屏蔽 QUIC / STUN / DoT、防回环、局域网直连等），
  并进入「控制全局附加规则」为单个配置开关全局规则。
- **工具**：规则列表、实时日志、内核启停与运行参数。
- **主页实时会话**：主页卡片列出当前连接（链接、命中规则、DNS、流量），1.6 秒自动刷新，可复制链接、关闭单条或全部会话，点卡片原地展开详情，支持折叠并记忆状态。
- **订阅（Sub-Store）**：底部新增「订阅」页签，内嵌 Sub-Store 页面（https://123.subzz.cc.cd/），可直接在此管理订阅。
- **界面美化**：渐变背景、毛玻璃卡片、卡片入场动画、呼吸状态点、涡轮电源键、悬浮毛玻璃底栏、渐变流量条等。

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
