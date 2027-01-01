# Android 客户端（完整 VPN 版）

这是 Mihomo Proxy 的 Android 实现：应用内嵌控制面板与唯一预置内核
**Dance RS+Smart+钉钉直连**（[chinalfg/dance-rs](https://github.com/chinalfg/dance-rs) v0.5.20），
通过 Android `VpnService` 建立 TUN 接管整机 TCP/UDP 流量，无需 root。

## 结构

- `app/` Kotlin/Java 原生壳：`nativeui/NativeActivity`（Compose 界面）、`MihomoVpnService`（VpnService）、
  `VpnController`（实现 AAR 的 `Callbacks` 接口）、`MihomoBoxApp`（初始化 Go 侧）。
- `mobilebox-go/` 放进 mihomo 源码树的 Go 封装（移动端后端）：提供 HTTP API
  （与 `server.py` 相同的 `/api/*`）与预置内核解压/管理，打成 AAR 在 App 进程内运行；
  `preset/dance-rs.gz` 是随包预置的 Dance RS 内核。
- `keystore/mihomobox.jks`：发布签名密钥（store/key 口令均为 `mihomobox`）。

## 运行流程

1. `MihomoBoxApp.onCreate` 调用 `Mobilebox.init(filesDir/box)`，启动 `127.0.0.1:18080`
   的本地服务（只提供 API，此时内核未启动）。
2. `NativeActivity` 首次启动时用 `VpnService.prepare()` 申请 VPN 权限，界面为原生
   Compose 页面，经 `http://127.0.0.1:18080/api/*` 调本地服务。
3. 界面里点「启动」→ `/api/core/start` → Go 回调 `VpnController.startVPN()` →
   启动前台 `MihomoVpnService`。
4. `MihomoVpnService` 用 `VpnService.Builder` 建立 TUN（IPv4 `172.19.0.1/30`、DNS `172.19.0.2`，
   IPv6 `fdfe:dcba:9876::1/126`、DNS `fdfe:dcba:9876::2`，MTU 9000），`detachFd()` 后把 fd 交给
   `Mobilebox.coreStart(fd)`；Go 侧把 `tun.file-descriptor` 注入当前配置并启动预置的 Dance RS
   内核，由内核的 smoltcp 用户态 TCP/IP 栈（含 RFC 9438 CUBIC 拥塞控制）接管 TUN。
5. 本 App 通过 `addDisallowedApplication(packageName)` 排除在 VPN 之外，保证内核
   自己的出站连接和原生界面访问本地 API 不会回环。
6. 切换配置 / 保存配置时 Go 侧回调 `restartVPN()`，重建 TUN 并按新配置重启内核。

## 配置资源

配置页右上角的盒子图标进入「配置资源」，分为基础（附加规则、脚本）与进阶（代理、规则集、
筛选、图标集）。资源按配置名保存在 `config/resources.json`（`mobilebox/resources.go`）：

- 附加规则：以 `类型,内容,目标` 形式前置或后置插入 `rules`，可按需附加 `no-resolve`。
- 脚本：`function main(config) { ... return config }`，Go 侧用 goja 依次执行，超时 5 秒，
  出错只记录日志不会阻断启动。支持从 `.js` 文件上传（不经过复制粘贴，保留原始格式）、
  从远程 URL 导入与同步、启用开关、上移排序；「扩展 → 扩展脚本」可直接导入文件并启用。
- 代理 / 代理组：YAML 列表合并进 `proxies` / `proxy-groups`，同名覆盖。
- 规则集：生成 `rule-providers` 条目（http / file / inline）。
- 筛选、图标集：分别用于「代理」页的筛选标签与节点图标匹配，不写入内核配置。

每次保存资源若属于当前启用配置，会重新合成 `active.yaml` 并触发 VPN 重启。

## 构建

依赖：Android SDK（platform 36、build-tools 36）、NDK r26b、Go 1.26+、gomobile、Gradle 9.8+、Rust（含 `aarch64-linux-android` target 与 `cargo-ndk`）。

```bash
# 1) 编译 Dance RS 内核并替换预置包（在 dance-rs 源码根目录）
export ANDROID_NDK_HOME=/opt/android-sdk/ndk/26.1.10909125
cargo ndk -t arm64-v8a build --release --bin dance-rs
gzip -9 -c target/aarch64-linux-android/release/dance-rs > \
  ../mihomobox-repo/android/mobilebox-go/preset/dance-rs.gz

# 2) 编译 AAR（在 jieluojun/mihomo 源码根目录）
cp -r ../mihomobox-repo/android/mobilebox-go ./mobilebox
go get -tool golang.org/x/mobile/cmd/gobind@latest
go install golang.org/x/mobile/cmd/gomobile@latest
gomobile bind -target=android/arm64 -androidapi 24 -tags "with_gvisor,cmfa" \
  -o ../mihomobox-repo/android/app/libs/mobilebox.aar ./mobilebox

# 3) 编译 APK
cd ../mihomobox-repo/android
echo "sdk.dir=/opt/android-sdk" > local.properties
gradle assembleRelease
```

输出：`app/build/outputs/apk/release/app-release.apk`（arm64-v8a，约 33 MB）。

> 必须带 `cmfa` 标签：未带时 mihomo 的 `buildAndroidRules` 会以普通应用身份读取
> `/data/system/packages.xml` 获取应用 UID 表，Android 10+ 会返回 `permission denied`
> 导致 TUN 启动失败。`cmfa` 是 Clash Meta for Android 使用的同一套标签，会跳过该读取
> （以及关闭 loopback 探测、允许 VPN 外部路径等）。

## 已知限制

- 仅打包 `arm64-v8a`（当前主流手机）。
- 没有真机持续回归测试；若某些机型 `establish()` 被拒绝或回调启动慢，可在
  `MihomoVpnService` 中调整 MTU / DNS / 启动等待时间。
