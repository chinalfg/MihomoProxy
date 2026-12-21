# Android 客户端（完整 VPN 版）

这是 Mihomo Box 的 Android 实现：网页界面与 Linux 桌面版完全一致，内核仍是
`jieluojun/mihomo`（带 gVisor TUN 栈），但通过 Android `VpnService` 接管整机流量。

## 结构

- `app/` Kotlin/Java 壳：`MainActivity`（WebView）、`MihomoVpnService`（VpnService）、
  `VpnController`（实现 AAR 的 `Callbacks` 接口）、`MihomoBoxApp`（初始化 Go 侧）。
- `mobilebox-go/` 放进 mihomo 源码树的 Go 封装（移动端后端）：把 mihomo 内核、HTTP API
  （与 `server.py` 相同的 `/api/*`）和网页资源打成一个 AAR，在 App 进程内运行。
- `keystore/mihomobox.jks`：发布签名密钥（store/key 口令均为 `mihomobox`）。

## 运行流程

1. `MihomoBoxApp.onCreate` 调用 `Mobilebox.init(filesDir/box)`，启动 `127.0.0.1:18080`
   的本地服务（只提供界面和 API，此时内核未启动）。
2. `MainActivity` 首次启动时用 `VpnService.prepare()` 申请 VPN 权限，然后用 WebView
   打开 `http://127.0.0.1:18080/`。
3. 界面里点「启动」→ `/api/core/start` → Go 回调 `VpnController.startVPN()` →
   启动前台 `MihomoVpnService`。
4. `MihomoVpnService` 用 `VpnService.Builder` 建立 TUN（地址 `172.19.0.1/30`，
   路由 `0.0.0.0/0`，DNS `172.19.0.2`，MTU 9000），`detachFd()` 后把 fd 交给
   `Mobilebox.coreStart(fd)`；Go 侧把 `tun.file-descriptor` 注入当前配置并用 gVisor
   栈接管 TUN。
5. 本 App 通过 `addDisallowedApplication(packageName)` 排除在 VPN 之外，保证内核
   自己的出站连接和 WebView 访问本地 API 不会回环。
6. 切换配置 / 保存配置时 Go 侧回调 `restartVPN()`，重建 TUN 并按新配置重启内核。

## 配置资源

配置页右上角的盒子图标进入「配置资源」，分为基础（附加规则、脚本）与进阶（代理、规则集、
筛选、图标集）。资源按配置名保存在 `config/resources.json`（`mobilebox/resources.go`）：

- 附加规则：以 `类型,内容,目标` 形式前置或后置插入 `rules`，可按需附加 `no-resolve`。
- 脚本：`function main(config) { ... return config }`，Go 侧用 goja 依次执行，超时 5 秒，
  出错只记录日志不会阻断启动。
- 代理 / 代理组：YAML 列表合并进 `proxies` / `proxy-groups`，同名覆盖。
- 规则集：生成 `rule-providers` 条目（http / file / inline）。
- 筛选、图标集：分别用于「代理」页的筛选标签与节点图标匹配，不写入内核配置。

每次保存资源若属于当前启用配置，会重新合成 `active.yaml` 并触发 VPN 重启。

## 构建

依赖：Android SDK（platform 36、build-tools 36）、NDK r26b、Go 1.25+、gomobile、Gradle 9.8+。

```bash
# 1) 编译 AAR（在 jieluojun/mihomo 源码根目录）
cp -r android/mobilebox-go ./mobilebox
go get -tool golang.org/x/mobile/cmd/gobind@latest
go install golang.org/x/mobile/cmd/gomobile@latest
go install golang.org/x/mobile/cmd/gobind@latest
gomobile bind -target=android/arm64 -androidapi 24 -tags "with_gvisor,cmfa" \
  -o android/app/libs/mobilebox.aar ./mobilebox

# 2) 编译 APK
cd android
echo "sdk.dir=/opt/android-sdk" > local.properties
gradle assembleRelease
```

输出：`app/build/outputs/apk/release/app-release.apk`（arm64-v8a，约 41 MB）。

> 必须带 `cmfa` 标签：未带时 mihomo 的 `buildAndroidRules` 会以普通应用身份读取
> `/data/system/packages.xml` 获取应用 UID 表，Android 10+ 会返回 `permission denied`
> 导致 TUN 启动失败。`cmfa` 是 Clash Meta for Android 使用的同一套标签，会跳过该读取
> （以及关闭 loopback 探测、允许 VPN 外部路径等）。

## 已知限制

- 仅打包 `arm64-v8a`（当前主流手机）。
- TUN 只配置了 IPv4，IPv6 流量不经过 VPN。
- 没有真机持续回归测试；若某些机型 `establish()` 被拒绝或回调启动慢，可在
  `MihomoVpnService` 中调整 MTU / DNS / 启动等待时间。
