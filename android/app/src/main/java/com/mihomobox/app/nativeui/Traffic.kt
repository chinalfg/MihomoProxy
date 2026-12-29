package com.mihomobox.app.nativeui

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.mihomobox.app.OverlayBridge
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * 流量监控（联通 / 电信），移植自旧版 web/app.js 的 renderUnicom / renderTelecom /
 * overlayCardHtml。接口、请求字段、展示字段与旧版一一对应，不新增接口。
 * 凭据只经本机后端接口提交：密码 / token 输入框掩码、已存值不回显（仅显示
 * 「已保存」状态，联通 AppID 与手机号按旧版显示当前值），保存成功后清空
 * 密码 / token / 验证码输入框，不写日志。
 * 流量通知启停走同一个原生桥 OverlayBridge。齿轮抽屉内含桌面悬浮窗
 * （可拖动、单击展开/收起、双击微胶囊）开关与权限、自定义三态模板
 * 开关、预设风格与文案样式工坊，以及 2TS 式刷新间隔（秒）/
 * 息屏省电策略/无网暂停与通知模板；
 * 通知栏仍只一条「流量通知」。后端契约 GET/PUT /api/unicom/overlay。
 */
@Composable
fun TrafficPage(state: AppState, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // 运营商两壳共享：后端 overlay.carrier 为准（/api/unicom/overlay），
    // 本地 mihomo-carrier 仅作首帧缓存；进页 GET overlay 后覆盖，
    // 用户切换时同时写 overlay 与 ui-prefs.carrier。
    val prefs = remember {
        context.getSharedPreferences("mihomo", Context.MODE_PRIVATE)
    }
    var carrier by remember {
        mutableStateOf(
            if (prefs.getString("mihomo-carrier", "unicom") == "telecom") "telecom" else "unicom"
        )
    }
    var carrierFromBackend by remember { mutableStateOf(false) }

    var unicom by remember { mutableStateOf<JSONObject?>(null) }
    var telecom by remember { mutableStateOf<JSONObject?>(null) }
    var overlay by remember { mutableStateOf<JSONObject?>(null) }
    var overlayRunning by remember { mutableStateOf(false) }

    // 全局忙碌键：任一请求进行中禁用全部操作按钮，防重复点 / 并发冲突。
    var busy by remember { mutableStateOf<String?>(null) }

    var ucOnlineOpen by remember { mutableStateOf(false) }
    var ucCredOpen by remember { mutableStateOf(false) }
    var tcCredOpen by remember { mutableStateOf(false) }
    var overlayOpen by remember { mutableStateOf(false) }
    var workshopOpen by remember { mutableStateOf(false) }
    var showUcReset by remember { mutableStateOf(false) }

    // 联通在线获取 Cookie 表单
    var ucOnlineMobile by remember { mutableStateOf("") }
    var ucOnlineCode by remember { mutableStateOf("") }
    var ucOnlineAppId by remember { mutableStateOf("") }
    // 联通查询凭据表单（留空不修改，照旧版）
    var ucAppId by remember { mutableStateOf("") }
    var ucToken by remember { mutableStateOf("") }
    var ucPhone by remember { mutableStateOf("") }
    // 电信账号表单
    var tcPhone by remember { mutableStateOf("") }
    var tcPassword by remember { mutableStateOf("") }
    var tcCode by remember { mutableStateOf("") }
    // 流量通知 + 桌面悬浮窗表单（契约 GET/PUT /api/unicom/overlay）。
    // 三态模板在 UI 里用字面 \n \t 编辑，后端也按字面形态存（通知模板除外）。
    // 2TS 更新逻辑：秒间隔预设 5/15/30/60 + 自定义（有效最低 5 秒，
    // 默认 30），息屏降频/暂停，无网自动暂停。
    var ovIntervalSec by remember { mutableStateOf(30) }
    var ovIntervalCustom by remember { mutableStateOf(false) }
    var ovIntervalText by remember { mutableStateOf("30") }
    var ovScreenOffSlow by remember { mutableStateOf(true) }
    var ovEnergySaving by remember { mutableStateOf(false) }
    var ovNetworkAutoPause by remember { mutableStateOf(true) }
    var ovTemplate by remember { mutableStateOf("时: t2\\n剩: g1\\n耗: c\\n免: f") }
    var ovFloating by remember { mutableStateOf(true) }
    var ovCustom by remember { mutableStateOf(true) }
    var ovPreset by remember { mutableStateOf(OV_DEFAULT_PRESET) }
    var ovTplCollapsed by remember { mutableStateOf(ovNeonPreset.collapsed) }
    var ovTplExpanded by remember { mutableStateOf(ovNeonPreset.expanded) }
    var ovTplCapsule by remember { mutableStateOf(ovNeonPreset.capsule) }
    var ovFontSize by remember { mutableStateOf(12) }
    var ovPadding by remember { mutableStateOf(10) }
    var ovRadius by remember { mutableStateOf(14) }
    var ovBg by remember { mutableStateOf("#E6101626") }
    var ovFg by remember { mutableStateOf("#FFFFFF") }
    var ovOpacity by remember { mutableStateOf(0.92f) }
    var ovLineSpacing by remember { mutableStateOf(1.0f) }
    var ovBorder by remember { mutableStateOf(true) }
    // 后端 values：占位符 -> 当前真值，工坊预览优先用它，无值用样例
    var ovValues by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    // 悬浮窗上层显示权限（桥 hasPermission 真查，抽屉打开期间轮询刷新，
    // 从系统设置授权回来不用重开抽屉）
    var ovPermitted by remember { mutableStateOf(false) }

    fun toast(msg: String, long: Boolean = false) {
        if (msg.isBlank()) return // 协程取消的 friendlyError 为空串，静默
        Toast.makeText(
            context, msg, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT
        ).show()
    }

    fun launchBusy(key: String, block: suspend () -> Unit) {
        if (busy != null) return
        busy = key
        scope.launch {
            try {
                block()
            } finally {
                busy = null
            }
        }
    }

    fun refreshBridge() {
        try {
            val bridge = OverlayBridge(context)
            overlayRunning = bridge.running()
            ovPermitted = bridge.hasPermission()
        } catch (e: Exception) {
            // 桥不可用时保持上次状态，启动时再报错提示
        }
    }

    fun syncOverlayForm(r: JSONObject) {
        ovIntervalSec = ovOptNum(r, "interval_sec", 30.0).roundToInt().coerceIn(5, 9999)
        ovIntervalText = ovIntervalSec.toString()
        ovIntervalCustom = ovIntervalSec !in listOf(5, 15, 30, 60)
        ovScreenOffSlow = ovOptBool(r, "screen_off_slow_poll", true)
        ovEnergySaving = ovOptBool(r, "energy_saving_hide_screen_off", false)
        ovNetworkAutoPause = ovOptBool(r, "network_auto_pause", true)
        // 后端存的是真实换行，输入框里反转成字面 \n 显示（与 Web 壳一致）
        ovTemplate = r.optString("template", "")
            .ifBlank { "时: t2\\n剩: g1\\n耗: c\\n免: f" }
            .replace("\n", "\\n")
        // 悬浮窗字段：缺字段（旧后端/首次）用契约默认
        ovFloating = ovOptBool(r, "floating_enabled", true)
        ovCustom = ovOptBool(r, "custom_template_enabled", true)
        ovPreset = r.optString("preset", "").ifBlank { OV_DEFAULT_PRESET }
        ovTplCollapsed = ovTplFromBackend(r, "template_collapsed", ovNeonPreset.collapsed)
        ovTplExpanded = ovTplFromBackend(r, "template_expanded", ovNeonPreset.expanded)
        ovTplCapsule = ovTplFromBackend(r, "template_capsule", ovNeonPreset.capsule)
        ovFontSize = ovOptNum(r, "font_size", 12.0).roundToInt().coerceIn(8, 30)
        ovPadding = ovOptNum(r, "padding", 10.0).roundToInt().coerceIn(0, 24)
        ovRadius = ovOptNum(r, "radius", 14.0).roundToInt().coerceIn(0, 40)
        ovBg = ovNormalizeHex(r.optString("bg_color", ""), "#E6101626")
        ovFg = ovNormalizeHex(r.optString("fg_color", ""), "#FFFFFF")
        ovOpacity = ovOptNum(r, "opacity", 0.92).toFloat().coerceIn(0.2f, 1f)
        ovLineSpacing = ovOptNum(r, "line_spacing", 1.0).toFloat().coerceIn(0.5f, 2f)
        ovBorder = ovOptBool(r, "border", true)
        val vals = r.optJSONObject("values")
        if (vals != null) {
            val map = mutableMapOf<String, String>()
            val keys = vals.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                if (!vals.isNull(k)) map[k] = vals.opt(k)?.toString()?.trim().orEmpty()
            }
            ovValues = map
        }
    }

    suspend fun loadUnicom() {
        try {
            unicom = Api.request("GET", "/api/unicom")
        } catch (e: Exception) {
            unicom = JSONObject().put("configured", false)
        }
    }

    suspend fun loadTelecom() {
        try {
            telecom = Api.request("GET", "/api/telecom")
        } catch (e: Exception) {
            telecom = JSONObject().put("configured", false)
        }
    }

    suspend fun loadOverlay(syncForm: Boolean) {
        try {
            val r = Api.request("GET", "/api/unicom/overlay")
            overlay = r
            if (syncForm) syncOverlayForm(r)
            // 首次读到后端 carrier 即覆盖本地缓存（之后以用户切换为准，
            // 避免在途的切换 PUT 还没落盘就被旧值打回）
            if (!carrierFromBackend) {
                carrierFromBackend = true
                val remote = r.optString("carrier", "")
                if (remote == "unicom" || remote == "telecom") {
                    carrier = remote
                    prefs.edit().putString("mihomo-carrier", remote).apply()
                    // overlay 与 ui-prefs 不一致时以 overlay 为准回写 ui-prefs
                    try {
                        Api.request(
                            "PUT", "/api/ui-prefs",
                            JSONObject().put("carrier", remote),
                        )
                    } catch (e: Exception) {
                        // ui-prefs 同步失败不影响 overlay 权威值
                    }
                }
            }
        } catch (e: Exception) {
            overlay = null
        }
    }

    fun changeCarrier(key: String) {
        if (key == carrier) return
        carrier = key
        carrierFromBackend = true
        prefs.edit().putString("mihomo-carrier", key).apply()
        scope.launch {
            try {
                overlay = Api.request(
                    "PUT", "/api/unicom/overlay", JSONObject().put("carrier", key)
                )
            } catch (e: Exception) {
                // 写失败保留本地选择，下次进页以后端为准纠正
            }
            try {
                Api.request("PUT", "/api/ui-prefs", JSONObject().put("carrier", key))
            } catch (e: Exception) {
                // 同上
            }
        }
    }

    // 查询走运营商外部接口，给足超时（与订阅更新等慢操作同为 60 秒）；
    // 失败后照旧版重新 GET，把后端保存的 error 展示出来。
    suspend fun doUnicomQuery() {
        try {
            unicom = Api.request("POST", "/api/unicom/query", JSONObject(), 60_000)
            toast("查询完成")
        } catch (e: Exception) {
            toast(friendlyError(e), long = true)
            try {
                unicom = Api.request("GET", "/api/unicom")
            } catch (err: Exception) {
                // 保持上次数据
            }
        }
    }

    suspend fun doTelecomQuery() {
        try {
            telecom = Api.request("POST", "/api/telecom/query", JSONObject(), 60_000)
            toast("查询完成")
        } catch (e: Exception) {
            toast(friendlyError(e), long = true)
            try {
                telecom = Api.request("GET", "/api/telecom")
            } catch (err: Exception) {
                // 保持上次数据
            }
        }
    }

    // 保存提交全套表单字段（契约允许只提交改动字段，全套最稳）：
    // 运营商、刷新间隔（秒）/息屏策略/无网暂停、通知模板、悬浮窗/自定义开关、预设、三态模板
    // 与外观参数。enabled（服务启停）与 values/text_*（后端渲染）不提交。
    suspend fun saveOverlay() {
        val body = JSONObject()
        body.put("carrier", carrier)
        body.put("interval_sec", ovIntervalSec.coerceIn(5, 9999))
        body.put("screen_off_slow_poll", ovScreenOffSlow)
        body.put("energy_saving_hide_screen_off", ovEnergySaving)
        body.put("network_auto_pause", ovNetworkAutoPause)
        // 输入的字面换行标记转成真实换行再存（与 Web 壳一致）
        if (ovTemplate.isNotEmpty()) {
            body.put("template", ovTemplate.replace("\\n", "\n"))
        }
        body.put("floating_enabled", ovFloating)
        body.put("custom_template_enabled", ovCustom)
        body.put("preset", ovPreset)
        body.put("template_collapsed", ovTplToBackend(ovTplCollapsed))
        body.put("template_expanded", ovTplToBackend(ovTplExpanded))
        body.put("template_capsule", ovTplToBackend(ovTplCapsule))
        body.put("font_size", ovFontSize.coerceIn(8, 30))
        body.put("padding", ovPadding.coerceIn(0, 24))
        body.put("radius", ovRadius.coerceIn(0, 40))
        body.put("bg_color", ovNormalizeHex(ovBg, "#E6101626"))
        body.put("fg_color", ovNormalizeHex(ovFg, "#FFFFFF"))
        body.put("opacity", ovOpacity.coerceIn(0.2f, 1f).toDouble())
        body.put("line_spacing", ovLineSpacing.coerceIn(0.5f, 2f).toDouble())
        body.put("border", ovBorder)
        val r = Api.request("PUT", "/api/unicom/overlay", body)
        overlay = r
        syncOverlayForm(r)
        // 服务运行中时立即套用新模板/样式与轮询设置（间隔变更重启等待）
        try {
            OverlayBridge(context).refresh()
        } catch (e: Exception) {
            // 刷新失败下轮轮询仍会套用
        }
    }

    // 开关/预设即时保存：先改本地状态再走 saveOverlay，成功 toast，
    // 失败 toast 报错（本地状态保留，下次同步以后端为准）。
    fun saveOverlaySoon(key: String, okMsg: String) {
        launchBusy(key) {
            try {
                saveOverlay()
                toast(okMsg)
            } catch (e: Exception) {
                toast(friendlyError(e), long = true)
            }
        }
    }

    fun applyPreset(p: OvPreset) {
        ovPreset = p.id
        ovCustom = true
        ovTplCollapsed = p.collapsed
        ovTplExpanded = p.expanded
        ovTplCapsule = p.capsule
        ovFontSize = p.fontSize
        ovPadding = p.padding
        ovRadius = p.radius
        ovBg = p.bg
        ovFg = p.fg
        ovOpacity = p.opacity
        ovLineSpacing = p.lineSpacing
        ovBorder = p.border
        saveOverlaySoon("ovPreset", "已套用「${p.name}」")
    }

    LaunchedEffect(Unit) {
        loadUnicom()
        loadOverlay(syncForm = true)
        refreshBridge()
    }
    LaunchedEffect(carrier) {
        if (carrier == "telecom" && telecom == null) loadTelecom()
        // 不再进页就 PUT 本地 carrier 覆盖后端：后端为准，
        // 只有用户手动切换（changeCarrier）才写后端。
    }
    LaunchedEffect(overlayOpen) {
        if (overlayOpen) {
            refreshBridge()
            // 展开时刷新运行状态；表单已同步过则不覆盖正在编辑的内容，
            // 首次 GET 失败（overlay 为空）时重试并同步表单。
            loadOverlay(syncForm = overlay == null)
        }
    }
    // 抽屉打开期间轮询权限/运行状态：去系统设置授权回来即变「已授权」，
    // 不用关抽屉重开。
    LaunchedEffect(overlayOpen) {
        while (overlayOpen) {
            delay(1000)
            refreshBridge()
        }
    }

    if (showUcReset) {
        AlertDialog(
            onDismissRequest = { showUcReset = false },
            title = { Text("重置流量基准") },
            text = { Text("重置后「本次 / 首次查询的流量」基准会清空，确定吗？") },
            confirmButton = {
                TextButton(onClick = {
                    showUcReset = false
                    launchBusy("ucReset") {
                        try {
                            unicom = Api.request("POST", "/api/unicom/reset", JSONObject())
                            toast("已重置流量基准")
                        } catch (e: Exception) {
                            toast(friendlyError(e), long = true)
                        }
                    }
                }) { Text("重置", color = TealDark) }
            },
            dismissButton = {
                TextButton(onClick = { showUcReset = false }) {
                    Text("取消", color = TextSub)
                }
            },
        )
    }

    val scrollState = rememberScrollState()
    Box(Modifier.fillMaxSize().background(PageBg)) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 顶部：返回 + 标题
        Row(verticalAlignment = Alignment.CenterVertically) {
            // 返回键与 Web .round-btn / 原生子页一致：38dp 圆形
            Box(
                Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(SoftColor.copy(alpha = 0.55f))
                    .clickable { onBack() },
                contentAlignment = Alignment.Center,
            ) {
                Text("‹", fontSize = 20.sp, color = TextMain, maxLines = 1)
            }
            Spacer(Modifier.width(10.dp))
            Text(
                "流量监控",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = TextMain,
                maxLines = 1,
            )
        }

        if (carrier == "unicom") {
            val d = unicom
            if (d == null) {
                LoadingCard()
            } else {
                val cur = d.optJSONObject("current")
                val queried = ucTime(d.optLong("queried_at", 0))
                val pkg = d.optString("package", "")
                val genSub = when {
                    cur == null -> ""
                    cur.optDouble("general_total", 0.0) > 0 ->
                        "总量 " + ucFmt(cur.optDouble("general_total", 0.0)) +
                            " · 剩余 " + ucFmt(
                                max(
                                    0.0,
                                    cur.optDouble("general_total", 0.0) -
                                        cur.optDouble("general_used", 0.0)
                                )
                            )
                    else -> "总量 —"
                }
                val freeSub = when {
                    cur == null -> ""
                    cur.optBoolean("free_unlimited") -> "定向免流包（不限量）"
                    cur.optDouble("free_total", 0.0) > 0 ->
                        "总量 " + ucFmt(cur.optDouble("free_total", 0.0))
                    else -> ""
                }
                CarrierSummary(
                    title = "联通流量监控",
                    carrier = carrier,
                    onCarrierChange = { key -> changeCarrier(key) },
                    subtitle = (if (queried.isBlank()) "尚未查询" else "上次查询 $queried") +
                        if (pkg.isNotBlank()) " · $pkg" else "",
                    error = d.optString("error", ""),
                    queried = queried,
                    cur = cur,
                    prev = d.optJSONObject("prev"),
                    first = d.optJSONObject("first"),
                    genSub = genSub,
                    freeSub = freeSub,
                    balance = jsonText(d, "balance"),
                    extraLine = null,
                    note = "「本次查询的流量」为与上一次查询的差值，「首次查询流量」为与首次查询" +
                        "（或点「重置」后）的差值；运营商接口有几分钟延迟，手动查询即可。",
                    queryBusy = busy == "ucQuery",
                    anyBusy = busy != null,
                    onQuery = { launchBusy("ucQuery") { doUnicomQuery() } },
                    onReset = { if (busy == null) showUcReset = true },
                )

                // 在线获取 Cookie（照旧版流程：生成 AppID → 手机号+验证码登录 → 查询）
                WhiteCard {
                    CollapseHeader(
                        title = "在线获取 Cookie",
                        pillText = if (d.optBoolean("has_cookie")) "已登录" else "未登录",
                        pillGreen = d.optBoolean("has_cookie"),
                        open = ucOnlineOpen,
                        onToggle = { ucOnlineOpen = !ucOnlineOpen },
                    )
                    if (ucOnlineOpen) {
                        Spacer(Modifier.height(12.dp))
                        Note(
                            "填写联通手机号与短信验证码，由 get-cookie.mxzu.net 代为完成联通登录" +
                                "并返回 Cookie（仅在本机使用，手机号与验证码会发送给该第三方服务）。" +
                                "验证码在「中国联通」App 的登录页获取；AppID 点「生成」自动取。"
                        )
                        Spacer(Modifier.height(12.dp))
                        TrafficField(
                            label = "手机号",
                            value = ucOnlineMobile,
                            onValueChange = { ucOnlineMobile = it },
                            placeholder = "11 位联通手机号",
                            numeric = true,
                            maxLength = 11,
                        )
                        Spacer(Modifier.height(12.dp))
                        TrafficField(
                            label = "验证码",
                            value = ucOnlineCode,
                            onValueChange = { ucOnlineCode = it },
                            placeholder = "联通 App 获取的短信验证码",
                            numeric = true,
                            maxLength = 8,
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TrafficField(
                                label = "AppID",
                                value = ucOnlineAppId,
                                onValueChange = { ucOnlineAppId = it },
                                placeholder = "点右侧生成",
                                modifier = Modifier.weight(1f),
                            )
                            GhostAction(
                                text = if (busy == "ucGen") "获取中…" else "生成",
                                enabled = busy == null,
                                onClick = {
                                    launchBusy("ucGen") {
                                        try {
                                            val res = Api.request(
                                                "POST", "/api/unicom/online/appid",
                                                JSONObject(), 60_000,
                                            )
                                            ucOnlineAppId = res.optString("appid", "")
                                            toast("已生成 AppID")
                                        } catch (e: Exception) {
                                            toast(friendlyError(e), long = true)
                                        }
                                    }
                                },
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        PrimaryAction(
                            text = if (busy == "ucOnline") "登录中…" else "登录并查询",
                            enabled = busy == null,
                            onClick = {
                                val mobile = ucOnlineMobile.trim()
                                val code = ucOnlineCode.trim()
                                val appid = ucOnlineAppId.trim()
                                if (mobile.isEmpty() || code.isEmpty() || appid.isEmpty()) {
                                    toast("请填写手机号、验证码，并先生成 AppID")
                                } else {
                                    launchBusy("ucOnline") {
                                        try {
                                            unicom = Api.request(
                                                "POST", "/api/unicom/online/login",
                                                JSONObject()
                                                    .put("mobile", mobile)
                                                    .put("code", code)
                                                    .put("appid", appid),
                                                60_000,
                                            )
                                            ucOnlineCode = ""
                                            toast("登录成功，正在查询")
                                            busy = "ucQuery"
                                            doUnicomQuery()
                                        } catch (e: Exception) {
                                            toast(friendlyError(e), long = true)
                                        }
                                    }
                                }
                            },
                        )
                    }
                }

                // 查询凭据（AppID + token_online，留空不修改，照旧版）
                WhiteCard {
                    CollapseHeader(
                        title = "查询凭据",
                        pillText = if (d.optBoolean("configured")) "已配置" else "未配置",
                        pillGreen = d.optBoolean("configured"),
                        open = ucCredOpen,
                        onToggle = { ucCredOpen = !ucCredOpen },
                    )
                    if (ucCredOpen) {
                        Spacer(Modifier.height(12.dp))
                        Note(
                            "在联通 App 登录后，从手机里 Unicom/appid 文件或抓包中取出 AppID 与 " +
                                "token_online 填入（仅保存在本机，不会上传）。Cookie 失效或约 2 小时后" +
                                "会自动用这份凭据重新登录；token_online 过期后需重新获取一次。"
                        )
                        Spacer(Modifier.height(12.dp))
                        val savedAppId = d.optString("appid", "")
                        TrafficField(
                            label = "AppID" + when {
                                !d.optBoolean("has_token") -> ""
                                savedAppId.isNotBlank() -> "（已保存 $savedAppId，留空不修改）"
                                else -> "（已保存，留空不修改）"
                            },
                            value = ucAppId,
                            onValueChange = { ucAppId = it },
                            placeholder = "联通 App 的 appId",
                        )
                        Spacer(Modifier.height(12.dp))
                        TrafficField(
                            label = "token_online" +
                                if (d.optBoolean("has_token")) "（已保存，留空不修改）" else "",
                            value = ucToken,
                            onValueChange = { ucToken = it },
                            placeholder = "登录 token",
                            password = true,
                        )
                        Spacer(Modifier.height(12.dp))
                        val savedPhone = d.optString("phone", "")
                        TrafficField(
                            label = "手机号（可选，共享套餐按号码统计）" +
                                if (savedPhone.isNotBlank()) {
                                    "（当前 $savedPhone，留空不修改）"
                                } else {
                                    ""
                                },
                            value = ucPhone,
                            onValueChange = { ucPhone = it },
                            placeholder = "11 位手机号",
                            numeric = true,
                            maxLength = 11,
                        )
                        Spacer(Modifier.height(14.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            PrimaryAction(
                                text = if (busy == "ucSave") "保存中…" else "保存并查询",
                                enabled = busy == null,
                                onClick = {
                                    val body = JSONObject()
                                    if (ucAppId.trim().isNotEmpty()) {
                                        body.put("appid", ucAppId.trim())
                                    }
                                    if (ucToken.trim().isNotEmpty()) {
                                        body.put("token_online", ucToken.trim())
                                    }
                                    if (ucPhone.trim().isNotEmpty()) {
                                        body.put("phone", ucPhone.trim())
                                    } else if (savedPhone.isNotBlank() &&
                                        body.length() > 0
                                    ) {
                                        // phone 留空保留原值：后端 PUT 把缺省/
                                        // 空 phone 解成 "" 并清空已存号码，光不
                                        // 提交保不住；回填 GET 的脱敏值（数字
                                        // 不足 11 位）后端既不清空也不覆盖。
                                        body.put("phone", savedPhone)
                                    }
                                    if (body.length() == 0) {
                                        toast("请填写 AppID 或 token_online")
                                    } else {
                                        launchBusy("ucSave") {
                                            try {
                                                unicom = Api.request("PUT", "/api/unicom", body)
                                                ucToken = ""
                                                toast("凭据已保存")
                                                busy = "ucQuery"
                                                doUnicomQuery()
                                            } catch (e: Exception) {
                                                toast(friendlyError(e), long = true)
                                            }
                                        }
                                    }
                                },
                            )
                            val freshText = when {
                                d.optBoolean("cookie_fresh") -> "登录态有效"
                                d.optBoolean("has_token") -> "下次查询会自动登录"
                                else -> ""
                            }
                            if (freshText.isNotEmpty()) {
                                Spacer(Modifier.width(10.dp))
                                Text(freshText, fontSize = 13.sp, color = TextSub, maxLines = 1)
                            }
                        }
                    }
                }
            }
        } else {
            val d = telecom
            if (d == null) {
                LoadingCard()
            } else {
                val cur = d.optJSONObject("current")
                val queried = ucTime(d.optLong("queried_at", 0))
                val genSub = if (cur != null && cur.optDouble("general_total", 0.0) > 0) {
                    "总量 " + ucFmt(cur.optDouble("general_total", 0.0)) +
                        " · 剩余 " + ucFmt(
                            max(
                                0.0,
                                cur.optDouble("general_total", 0.0) -
                                    cur.optDouble("general_used", 0.0)
                            )
                        )
                } else {
                    ""
                }
                val freeSub = if (cur != null && cur.optDouble("free_total", 0.0) > 0) {
                    "总量 " + ucFmt(cur.optDouble("free_total", 0.0)) +
                        " · 剩余 " + ucFmt(
                            max(
                                0.0,
                                cur.optDouble("free_total", 0.0) -
                                    cur.optDouble("free_used", 0.0)
                            )
                        )
                } else {
                    ""
                }
                val voiceTotal = jsonText(d, "voice_total")
                CarrierSummary(
                    title = "电信流量监控",
                    carrier = carrier,
                    onCarrierChange = { key -> changeCarrier(key) },
                    subtitle = if (queried.isBlank()) "尚未查询" else "上次查询 $queried",
                    error = d.optString("error", ""),
                    queried = queried,
                    cur = cur,
                    prev = d.optJSONObject("prev"),
                    first = d.optJSONObject("first"),
                    genSub = genSub,
                    freeSub = freeSub,
                    balance = jsonText(d, "balance"),
                    extraLine = if (voiceTotal.isNotBlank()) {
                        "语音：已用 " + jsonText(d, "voice_used", zeroAsBlank = false)
                            .ifBlank { "0" } + " / " + voiceTotal + " 分钟"
                    } else {
                        null
                    },
                    note = null,
                    queryBusy = busy == "tcQuery",
                    anyBusy = busy != null,
                    onQuery = { launchBusy("tcQuery") { doTelecomQuery() } },
                    onReset = {
                        launchBusy("tcReset") {
                            try {
                                telecom = Api.request(
                                    "POST", "/api/telecom/reset", JSONObject()
                                )
                            } catch (e: Exception) {
                                toast(friendlyError(e), long = true)
                            }
                        }
                    },
                )

                // 电信账号（服务密码保存 + 短信登录，照旧版流程）
                WhiteCard {
                    CollapseHeader(
                        title = "电信账号",
                        pillText = if (d.optBoolean("configured")) "已配置" else "未配置",
                        pillGreen = d.optBoolean("configured"),
                        open = tcCredOpen,
                        onToggle = { tcCredOpen = !tcCredOpen },
                    )
                    if (tcCredOpen) {
                        Spacer(Modifier.height(12.dp))
                        Note(
                            "填写电信手机号与服务密码（6 位数字，网上营业厅查询密码），仅保存在本机，" +
                                "直接向中国电信官方接口登录查询，不经第三方。"
                        )
                        Spacer(Modifier.height(12.dp))
                        val savedPhone = d.optString("phone", "")
                        TrafficField(
                            label = "手机号" +
                                if (savedPhone.isNotBlank()) "（当前 $savedPhone）" else "",
                            value = tcPhone,
                            onValueChange = { tcPhone = it },
                            placeholder = "11 位电信手机号",
                            numeric = true,
                            maxLength = 11,
                        )
                        Spacer(Modifier.height(12.dp))
                        TrafficField(
                            label = "服务密码" +
                                if (d.optBoolean("configured")) "（已保存，留空不修改）" else "",
                            value = tcPassword,
                            onValueChange = { tcPassword = it },
                            placeholder = "6 位服务密码",
                            password = true,
                            numeric = true,
                            maxLength = 6,
                        )
                        Spacer(Modifier.height(14.dp))
                        PrimaryAction(
                            text = if (busy == "tcSave") "保存中…" else "保存并查询",
                            enabled = busy == null,
                            onClick = {
                                // 照旧版：phone / password 始终发送（留空由后端保留已存值）
                                val body = JSONObject()
                                    .put("phone", tcPhone.trim())
                                    .put("password", tcPassword.trim())
                                launchBusy("tcSave") {
                                    try {
                                        telecom = Api.request("PUT", "/api/telecom", body)
                                        tcPassword = ""
                                        busy = "tcQuery"
                                        doTelecomQuery()
                                    } catch (e: Exception) {
                                        toast(friendlyError(e), long = true)
                                    }
                                }
                            },
                        )
                        Spacer(Modifier.height(16.dp))
                        Note(
                            "服务密码登录报「设备未信任」时用短信登录：先点「发送验证码」" +
                                "（自动过滑块），收到短信后填验证码登录。"
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TrafficField(
                                label = "短信验证码",
                                value = tcCode,
                                onValueChange = { tcCode = it },
                                placeholder = "6 位验证码",
                                numeric = true,
                                maxLength = 6,
                                modifier = Modifier.weight(1f),
                            )
                            GhostAction(
                                text = if (busy == "tcSmsSend") "发送中…" else "发送验证码",
                                enabled = busy == null,
                                onClick = {
                                    val phone = tcPhone.trim()
                                    launchBusy("tcSmsSend") {
                                        try {
                                            Api.request(
                                                "POST", "/api/telecom/sms/send",
                                                JSONObject().put("phone", phone),
                                                60_000,
                                            )
                                            toast("验证码已发送")
                                        } catch (e: Exception) {
                                            toast(friendlyError(e), long = true)
                                        }
                                    }
                                },
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        PrimaryAction(
                            text = if (busy == "tcSmsLogin") "登录中…" else "短信登录并查询",
                            enabled = busy == null,
                            onClick = {
                                val body = JSONObject()
                                    .put("phone", tcPhone.trim())
                                    .put("code", tcCode.trim())
                                launchBusy("tcSmsLogin") {
                                    try {
                                        telecom = Api.request(
                                            "POST", "/api/telecom/sms/login", body, 60_000
                                        )
                                        tcCode = ""
                                        toast("登录并查询完成")
                                    } catch (e: Exception) {
                                        toast(friendlyError(e), long = true)
                                        try {
                                            telecom = Api.request("GET", "/api/telecom")
                                        } catch (err: Exception) {
                                            // 保持上次数据
                                        }
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }
    // 齿轮按键（与 Web 壳同款：58dp、圆角 18、主题色）：点按打开流量通知设置
    Box(
        Modifier
            .align(Alignment.BottomEnd)
            .padding(end = 18.dp, bottom = 22.dp)
            .size(58.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Teal)
            .clickable { overlayOpen = true },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Filled.Settings,
            contentDescription = "流量通知设置",
            tint = Color.White,
            modifier = Modifier.size(26.dp),
        )
    }
    }
    // 流量通知设置抽屉：齿轮点开。桌面悬浮窗开关/权限、自定义模板开关、
    // 预设风格、文案样式工坊入口，及刷新间隔/息屏策略 + 通知模板 + 保存/启动停止。
    if (overlayOpen) {
        val carrierName = if (carrier == "telecom") "电信" else "联通"
        // 悬浮窗与 Web 壳 .modal 对齐：底部抽屉而非居中弹窗——贴底全宽
        // （max 560）、上圆角 24 下直角、最高 84% 屏高、遮罩浅 38%/深 64%、
        // 26px 上滑 + 淡入 260ms，点遮罩关闭。
        var sheetVisible by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { sheetVisible = true }
        Dialog(
            onDismissRequest = { overlayOpen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            val view = LocalView.current
            val dark = LiveTheme.palette.dark
            SideEffect {
                (view.parent as? DialogWindowProvider)?.window
                    ?.setDimAmount(if (dark) 0.64f else 0.38f)
            }
            val maxSheetHeight = (LocalConfiguration.current.screenHeightDp * 0.84f).dp
            Box(
                Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { overlayOpen = false },
                contentAlignment = Alignment.BottomCenter,
            ) {
                AnimatedVisibility(
                    visible = sheetVisible,
                    enter = slideInVertically(tween(260)) { 26 } +
                        fadeIn(tween(260), initialAlpha = 0.4f),
                ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .heightIn(max = maxSheetHeight)
                    .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    .background(CardColor)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { /* 点抽屉内部不关闭 */ }
                    .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 20.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(bottom = 8.dp),
                ) {
                    Text(
                        "流量通知",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextMain,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(BorderColor)
                            .clickable { overlayOpen = false },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("✕", color = TextSub, fontSize = 20.sp)
                    }
                }
                Column(
                    Modifier
                        .verticalScroll(rememberScrollState())
                        .clip(RoundedCornerShape(22.dp))
                        .background(CardColor)
                        .border(1.dp, BorderColor, RoundedCornerShape(22.dp))
                        .padding(14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "流量通知（$carrierName）",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextMain,
                            modifier = Modifier.weight(1f),
                        )
                        Pill(if (overlayRunning) "运行中" else "未启动", overlayRunning)
                    }
                    Spacer(Modifier.height(6.dp))
                    Note("显示哪张卡跟随流量页的联通/电信切换，当前：$carrierName。")
                    Spacer(Modifier.height(8.dp))
                    // ① 桌面悬浮窗开关 + 上层显示权限状态
                    OvSwitchRow(
                        title = "显示桌面悬浮窗",
                        subtitle = if (ovPermitted) {
                            "已授权 · 可拖动，单击展开/收起，双击微胶囊"
                        } else {
                            "未授权 · 桌面卡片需要上层显示权限"
                        },
                        checked = ovFloating,
                        enabled = busy == null,
                    ) { on ->
                        ovFloating = on
                        if (on && !ovPermitted) {
                            toast("悬浮窗未授权，点「未授权，去授权」开启桌面卡片", long = true)
                        }
                        saveOverlaySoon(
                            "ovFloating",
                            if (on) "桌面悬浮窗已开启" else "桌面悬浮窗已关闭",
                        )
                    }
                    if (!ovPermitted) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(bottom = 4.dp),
                        ) {
                            Text(
                                "上层显示权限未授予，悬浮窗不会出现在桌面",
                                fontSize = 12.sp,
                                color = TextSub,
                                modifier = Modifier.weight(1f),
                            )
                            GhostAction(
                                text = "未授权，去授权",
                                enabled = true,
                                onClick = {
                                    try {
                                        OverlayBridge(context).openPermission()
                                    } catch (e: Exception) {
                                        toast("打开授权页失败", long = true)
                                    }
                                },
                            )
                        }
                    }
                    // ② 自定义悬浮窗模板开关
                    OvSwitchRow(
                        title = "启用自定义悬浮窗模板",
                        subtitle = if (ovCustom) {
                            "已启用 · 桌面卡片按下方模板与配色渲染"
                        } else {
                            "未启用 · 桌面卡片用标准文案渲染"
                        },
                        checked = ovCustom,
                        enabled = busy == null,
                    ) { on ->
                        ovCustom = on
                        saveOverlaySoon(
                            "ovCustom",
                            if (on) "自定义悬浮窗模板已启用" else "已切回标准文案",
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    // ③ 一键套用预设风格（左右滑动胶囊排，点选即套用并保存）
                    Text(
                        "一键套用预设风格（左右滑动）",
                        fontSize = 13.sp,
                        color = TextSub,
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ovPresets.forEach { p ->
                            OvPresetChip(
                                preset = p,
                                selected = ovPreset == p.id,
                                enabled = busy == null,
                            ) { applyPreset(p) }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    // ④ 悬浮窗文案与样式工坊入口
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(SoftColor.copy(alpha = 0.45f))
                            .border(1.dp, BorderColor, RoundedCornerShape(14.dp))
                            .clickable { workshopOpen = true }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Teal),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("Aa", color = Color.White, fontSize = 14.sp,
                                fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                "悬浮窗文案与样式工坊",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextMain,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "编辑三态模板、一键插入变量、调节字号透明圆角",
                                fontSize = 12.sp,
                                color = TextSub,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "定制 ›",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TealDark,
                            maxLines = 1,
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    // ⑤ 2TS 刷新间隔（秒）+ 息屏省电策略 + 无网暂停
                    Text(
                        "刷新间隔",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextMain,
                        maxLines = 1,
                    )
                    Text(
                        "当前每 $ovIntervalSec 秒自动向运营商查询一次",
                        fontSize = 12.sp,
                        color = TextSub,
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(5, 15, 30, 60).forEach { sec ->
                            OvChip(
                                "${sec}s",
                                selected = !ovIntervalCustom && ovIntervalSec == sec,
                                modifier = Modifier.weight(1f),
                            ) {
                                if (busy == null) {
                                    ovIntervalCustom = false
                                    ovIntervalSec = sec
                                    ovIntervalText = sec.toString()
                                    saveOverlaySoon("ovInterval", "刷新间隔已改为 ${sec} 秒")
                                }
                            }
                        }
                        OvChip(
                            "自定义",
                            selected = ovIntervalCustom,
                            modifier = Modifier.weight(1.2f),
                        ) { ovIntervalCustom = !ovIntervalCustom }
                    }
                    if (ovIntervalCustom) {
                        Spacer(Modifier.height(10.dp))
                        TrafficField(
                            label = "自定义间隔（秒，最低 5 秒，保存后生效）",
                            value = ovIntervalText,
                            onValueChange = { raw ->
                                val digits = raw.filter { it.isDigit() }.take(4)
                                ovIntervalText = digits
                                digits.toIntOrNull()?.let { parsed ->
                                    if (parsed >= 3) ovIntervalSec = parsed.coerceIn(5, 9999)
                                }
                            },
                            placeholder = "30",
                            numeric = true,
                            maxLength = 4,
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        "息屏省电策略",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextMain,
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val screenOffIdx = when {
                            ovEnergySaving -> 2
                            ovScreenOffSlow -> 1
                            else -> 0
                        }
                        listOf("常驻轮询", "息屏降频", "息屏暂停").forEachIndexed { idx, label ->
                            OvChip(
                                label,
                                selected = screenOffIdx == idx,
                                modifier = Modifier.weight(1f),
                            ) {
                                if (busy == null && screenOffIdx != idx) {
                                    when (idx) {
                                        0 -> {
                                            ovScreenOffSlow = false
                                            ovEnergySaving = false
                                        }
                                        1 -> {
                                            ovScreenOffSlow = true
                                            ovEnergySaving = false
                                        }
                                        else -> {
                                            ovScreenOffSlow = true
                                            ovEnergySaving = true
                                        }
                                    }
                                    saveOverlaySoon("ovScreenOff", "息屏策略已改为$label")
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Note(
                        when {
                            ovEnergySaving -> "锁屏隐藏悬浮窗并暂停轮询，亮屏/解锁立即刷新"
                            ovScreenOffSlow -> "锁屏自动降频轮询（至少 120 秒），解锁立即刷新"
                            else -> "锁屏保持设定秒数持续轮询（耗电较高）"
                        }
                    )
                    OvSwitchRow(
                        title = "无网自动暂停",
                        subtitle = "没网时不查运营商，网络恢复立即刷新",
                        checked = ovNetworkAutoPause,
                        enabled = busy == null,
                    ) { on ->
                        ovNetworkAutoPause = on
                        saveOverlaySoon(
                            "ovNetPause",
                            if (on) "无网自动暂停已开启" else "无网自动暂停已关闭",
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    TrafficField(
                        label = "通知显示内容模板",
                        value = ovTemplate,
                        onValueChange = { ovTemplate = it },
                        placeholder = "时: t2\\n剩: g1\\n耗: c\\n免: f",
                        minLines = 3,
                    )
                    Spacer(Modifier.height(8.dp))
                    Note(
                        "通知与悬浮窗同一套占位符，选联通显示联通、选电信显示电信：" +
                            "卡名 运营商 t1 日期 t2 时间 g1 通用剩余 g2 通用总量 " +
                            "c 通用已用 f 定向已用 f2 定向总量 m 余额 p 套餐名 [number] 查询次数；" +
                            "\\n 换行，\\t 分栏。悬浮窗三态文案在上方工坊里编辑。"
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GhostAction(
                            text = if (busy == "ovSave") "保存中…" else "保存",
                            enabled = busy == null,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                launchBusy("ovSave") {
                                    try {
                                        saveOverlay()
                                        toast("流量通知设置已保存")
                                    } catch (e: Exception) {
                                        toast(friendlyError(e), long = true)
                                    }
                                }
                            },
                        )
                        PrimaryAction(
                            text = when {
                                busy == "ovToggle" && overlayRunning -> "停止中…"
                                busy == "ovToggle" -> "启动中…"
                                overlayRunning -> "停止"
                                else -> "启动"
                            },
                            enabled = busy == null,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                launchBusy("ovToggle") {
                                    try {
                                        val bridge = OverlayBridge(context)
                                        if (bridge.running()) {
                                            try {
                                                bridge.stop()
                                            } catch (e: Exception) {
                                                // 与 Web 壳一致：停止失败忽略，继续同步后端开关
                                            }
                                            try {
                                                Api.request(
                                                    "POST", "/api/unicom/overlay/toggle",
                                                    JSONObject().put("enabled", false),
                                                )
                                            } catch (e: Exception) {
                                                // 与 Web 壳一致：开关同步失败忽略
                                            }
                                            loadOverlay(syncForm = false)
                                            refreshBridge()
                                            toast("流量通知已停止")
                                        } else {
                                            saveOverlay()
                                            try {
                                                Api.request(
                                                    "POST", "/api/unicom/overlay/toggle",
                                                    JSONObject().put("enabled", true),
                                                )
                                            } catch (e: Exception) {
                                                // 与 Web 壳一致：开关同步失败忽略
                                            }
                                            val ok = try {
                                                bridge.start()
                                            } catch (e: Exception) {
                                                false
                                            }
                                            if (!ok) {
                                                // 启动失败回滚 enabled，避免下次进来误报运行中
                                                try {
                                                    Api.request(
                                                        "POST", "/api/unicom/overlay/toggle",
                                                        JSONObject().put("enabled", false),
                                                    )
                                                } catch (e: Exception) {
                                                    // 回滚失败忽略，下次打开按服务实际状态显示
                                                }
                                                loadOverlay(syncForm = false)
                                                refreshBridge()
                                                toast("流量通知服务启动失败", long = true)
                                            } else {
                                                loadOverlay(syncForm = false)
                                                refreshBridge()
                                                // 通知照常启动；悬浮窗开了但没授权时提醒去授权
                                                if (ovFloating && !ovPermitted) {
                                                    toast(
                                                        "流量通知已启动；悬浮窗未授权，" +
                                                            "点「未授权，去授权」开启桌面卡片",
                                                        long = true,
                                                    )
                                                } else {
                                                    toast("流量通知已启动")
                                                }
                                            }
                                        }
                                    } catch (e: Exception) {
                                        toast(friendlyError(e), long = true)
                                    }
                                }
                            },
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Note(
                        "桌面悬浮窗可拖动：单击展开/收起，双击切微胶囊；关掉上方开关" +
                            "则只剩通知。通知栏仍只一条「流量通知」：VPN 运行时停止按钮" +
                            "也在这条上，不再另出「运行中」通知。查询仍走本机 Go 后端，" +
                            "不会额外上传凭据。"
                    )
                }
            }
                }
            }
        }
    }

    // 悬浮窗文案与样式工坊（约 94% 高底部抽屉，叠在流量通知抽屉之上）
    if (workshopOpen) {
        OverlayWorkshopDialog(
            initial = OvWorkshopDraft(
                collapsed = ovTplCollapsed,
                expanded = ovTplExpanded,
                capsule = ovTplCapsule,
                fontSize = ovFontSize,
                padding = ovPadding,
                radius = ovRadius,
                bg = ovBg,
                fg = ovFg,
                opacity = ovOpacity,
                lineSpacing = ovLineSpacing,
                border = ovBorder,
            ),
            values = ovValues,
            carrierName = if (carrier == "telecom") "电信" else "联通",
            saving = busy == "ovWorkshop",
            onClose = { workshopOpen = false },
            onSave = { draft ->
                if (busy == null) {
                    ovTplCollapsed = draft.collapsed
                    ovTplExpanded = draft.expanded
                    ovTplCapsule = draft.capsule
                    ovFontSize = draft.fontSize
                    ovPadding = draft.padding
                    ovRadius = draft.radius
                    ovBg = ovNormalizeHex(draft.bg, "#E6101626")
                    ovFg = ovNormalizeHex(draft.fg, "#FFFFFF")
                    ovOpacity = draft.opacity
                    ovLineSpacing = draft.lineSpacing
                    ovBorder = draft.border
                    ovCustom = true
                    launchBusy("ovWorkshop") {
                        try {
                            saveOverlay()
                            toast("已保存并启用自定义悬浮窗模板")
                            workshopOpen = false
                        } catch (e: Exception) {
                            toast(friendlyError(e), long = true)
                        }
                    }
                }
            },
        )
    }
}

// ---------------------------------------------------------------- 悬浮窗预设与工坊

/** 一套预设风格：三态模板（字面 \n \t 编辑形态）+ 全套外观。 */
private data class OvPreset(
    val id: String,
    val name: String,
    val collapsed: String,
    val expanded: String,
    val capsule: String,
    val fontSize: Int,
    val padding: Int,
    val radius: Int,
    val bg: String,
    val fg: String,
    val opacity: Float,
    val lineSpacing: Float,
    val border: Boolean,
)

private const val OV_DEFAULT_PRESET = "neon"

// 预设模板只用本 App 占位符（卡名 t1 t2 g1 g2 c f f2 m p）与样式语法
// [文字](#HEX) [[g1]](#HEX) {标签}(#HEX) **粗** `等宽` __下划线__；
// 字面文字不放单个小写 c/f/m/p，避免撞占位符。
private val ovPresets = listOf(
    OvPreset(
        id = "smart", name = "智能双栏",
        collapsed = "[卡名](#7DD3FC) 剩余 **g1**\\n定向已用 **f**\\t已耗 c",
        expanded = "[卡名](#7DD3FC) [t1](#94A3B8) [t2](#94A3B8)\\n" +
            "通用剩余 **g1**\\t总量 g2\\n定向已用 **f**\\t定向总量 f2\\n已耗 c\\t余额 m",
        capsule = "剩余 **g1**",
        fontSize = 12, padding = 10, radius = 14,
        bg = "#E60B1B3A", fg = "#FFFFFF",
        opacity = 0.92f, lineSpacing = 1.0f, border = true,
    ),
    OvPreset(
        id = "classic", name = "1TS原版极简",
        collapsed = "卡名 t2\\n剩余 g1\\n已耗 c",
        expanded = "卡名 t1 t2\\n通用剩余 g1 / g2\\n定向已用 f / f2\\n已耗 c 余额 m",
        capsule = "g1",
        fontSize = 12, padding = 8, radius = 8,
        bg = "#EB101216", fg = "#FFFFFF",
        opacity = 0.95f, lineSpacing = 1.0f, border = false,
    ),
    // neon 三态模板与后端 defaultTemplateCollapsed/Expanded/Capsule 一致
    OvPreset(
        id = "neon", name = "1TS+霓虹双栏",
        collapsed = "[时:](#7DD3FC)**t2**\\t[卡名](#F9A8D4)\\n" +
            "[剩:](#7DD3FC)**g1**\\t[耗:](#F9A8D4)**c**\\t[免:](#A7F3D0)**f**",
        expanded = "**[卡名](#F9A8D4)** p\\n[时:](#7DD3FC)t1 t2\\n" +
            "[通用](#7DD3FC) 剩 g1 / g2\\n[已耗](#F9A8D4) c\\t[定向](#A7F3D0) f / f2\\n" +
            "[余额](#FDE68A) m",
        capsule = "[剩:](#7DD3FC)**g1**",
        fontSize = 12, padding = 10, radius = 14,
        bg = "#E6101626", fg = "#FFFFFF",
        opacity = 0.92f, lineSpacing = 1.0f, border = true,
    ),
    OvPreset(
        id = "colorful", name = "炫彩全览+话费",
        collapsed = "[卡名](#F0ABFC) [t2](#FDE68A)\\n剩余 **g1**\\t余额 [m](#4ADE80)",
        expanded = "[卡名](#F0ABFC) [p](#FDE68A)\\n" +
            "{通用}(#EC4899) 剩余 **g1** / g2\\n" +
            "{定向}(#06B6D4) 已用 **f** / f2\\n" +
            "已耗 [c](#F87171)\\t余额 [m](#4ADE80)\\n[t1](#94A3B8) [t2](#94A3B8)",
        capsule = "[g1](#F0ABFC) · [m](#4ADE80)",
        fontSize = 13, padding = 12, radius = 22,
        bg = "#E62A0A4A", fg = "#FFFFFF",
        opacity = 0.95f, lineSpacing = 1.2f, border = true,
    ),
    OvPreset(
        id = "transparent", name = "无底透明浮字",
        collapsed = "[卡名](#7DD3FC) **g1**\\n定向 **f**\\t[t2](#E2E8F0)",
        expanded = "[卡名](#7DD3FC) [t2](#E2E8F0)\\n" +
            "通用剩余 **g1**\\t已耗 [c](#FCA5A5)\\n定向已用 **f**\\t余额 [m](#86EFAC)",
        capsule = "**g1**",
        fontSize = 13, padding = 4, radius = 0,
        bg = "#00000000", fg = "#FFFFFF",
        opacity = 1.0f, lineSpacing = 1.2f, border = false,
    ),
    OvPreset(
        id = "capsule", name = "紧凑胶囊",
        collapsed = "卡名 **g1** · t2",
        expanded = "卡名 剩余 **g1**\\n定向 f · 已耗 c · t2",
        capsule = "g1",
        fontSize = 11, padding = 6, radius = 22,
        bg = "#EB101216", fg = "#FFFFFF",
        opacity = 0.95f, lineSpacing = 0.85f, border = true,
    ),
)

/** 默认三态模板 = neon 预设（契约默认，与后端一致以此为准）。 */
private val ovNeonPreset: OvPreset get() = ovPresets.first { it.id == OV_DEFAULT_PRESET }

/** 工坊草稿：三态模板 + 外观，保存时整套写回表单并开自定义。 */
private data class OvWorkshopDraft(
    val collapsed: String,
    val expanded: String,
    val capsule: String,
    val fontSize: Int,
    val padding: Int,
    val radius: Int,
    val bg: String,
    val fg: String,
    val opacity: Float,
    val lineSpacing: Float,
    val border: Boolean,
)

private fun ovOptBool(r: JSONObject, name: String, fallback: Boolean): Boolean =
    if (r.has(name) && !r.isNull(name)) r.optBoolean(name, fallback) else fallback

private fun ovOptNum(r: JSONObject, name: String, fallback: Double): Double {
    if (!r.has(name) || r.isNull(name)) return fallback
    val v = r.optDouble(name, Double.NaN)
    return if (v.isNaN()) fallback else v
}

/** 后端三态模板（真实换行/制表）-> 编辑形态（字面 \n \t），空则用默认。 */
private fun ovTplFromBackend(r: JSONObject, name: String, fallback: String): String =
    r.optString(name, "").ifBlank { fallback }
        .replace("\n", "\\n")
        .replace("\t", "\\t")

/**
 * 编辑形态 -> 后端存储：后端按字面 \n \t 存三态模板（真实换行也接受），
 * 这里把编辑器里敲出的真实换行/制表归一成字面形态再提交。
 */
private fun ovTplToBackend(s: String): String =
    s.replace("\n", "\\n").replace("\t", "\\t")

/** HEX 归一：接受 #RRGGBB / #AARRGGBB（可缺 #），非法用 fallback。 */
private fun ovNormalizeHex(raw: String, fallback: String): String {
    val s = raw.trim().removePrefix("#").uppercase()
    val ok = (s.length == 6 || s.length == 8) && s.all { it in '0'..'9' || it in 'A'..'F' }
    return if (ok) "#$s" else fallback
}

private fun ovParseHexColor(raw: String, fallback: Color): Color {
    val s = ovNormalizeHex(raw, "")
    if (s.isEmpty()) return fallback
    val v = s.removePrefix("#").toLongOrNull(16) ?: return fallback
    return if (s.length == 9) {
        Color(v.toInt())
    } else {
        Color((0xFF000000L or v).toInt())
    }
}

/** 开关行（配色与 Settings2 SwitchRow 一致：开=主题绿）。 */
@Composable
private fun OvSwitchRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title, fontSize = 15.sp, color = TextMain, maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle, fontSize = 12.sp, color = TextSub, maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = Teal,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = BorderColor,
                uncheckedBorderColor = BorderColor,
            ),
        )
    }
}

/** 预设胶囊：底色小圆点 + 名称，选中高亮。 */
@Composable
private fun OvPresetChip(
    preset: OvPreset,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) Teal else SoftColor.copy(alpha = 0.55f))
            .border(
                1.dp,
                if (selected) Teal else BorderColor,
                RoundedCornerShape(50),
            )
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(ovParseHexColor(preset.bg, Color.DarkGray))
                .border(1.dp, BorderColor, CircleShape),
        )
        Spacer(Modifier.width(7.dp))
        Text(
            preset.name,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) Color.White else TextMain,
            maxLines = 1,
        )
    }
}

/**
 * 工坊预览渲染：模板（字面 \n \t）-> AnnotatedString。
 * 占位符优先用后端 values 真值，无值用样例；样式语法先于占位符解析，
 * 故 (#HEX) 里的 f 等字母不会被误替换。\t 转空格分栏。
 * 支持 [文字](#HEX) 彩字、[[g1]](#HEX)、{标签}(#HEX) 底色块、
 * **粗**、`等宽`、__下划线__，可嵌套。
 */
private val ovPlaceholderKeys =
    listOf("卡名", "f2", "t1", "t2", "g1", "g2", "c", "f", "m", "p")

private val ovColorRe = Regex("""\[\[(.+?)\]\]\(#([0-9A-Fa-f]{6,8})\)""")
private val ovColorRe2 = Regex("""\[(.+?)\]\(#([0-9A-Fa-f]{6,8})\)""")
private val ovBgRe = Regex("""\{(.+?)\}\(#([0-9A-Fa-f]{6,8})\)""")

private fun ovSampleValue(key: String, carrierName: String): String = when (key) {
    "卡名" -> carrierName
    "t1" -> "12-29"
    "t2" -> "16:47"
    "g1" -> "30.00GB"
    "g2" -> "100.00GB"
    "c" -> "70.00GB"
    "f" -> "5.00GB"
    "f2" -> "50.00GB"
    "m" -> "88.00"
    "p" -> "畅享套餐"
    else -> key
}

private fun ovRenderTemplate(
    template: String,
    values: Map<String, String>,
    carrierName: String,
): AnnotatedString = buildAnnotatedString {
    ovParseInto(this, template, values, carrierName)
}

private fun ovParseInto(
    builder: AnnotatedString.Builder,
    s: String,
    values: Map<String, String>,
    carrierName: String,
) {
    var i = 0
    while (i < s.length) {
        when {
            s.startsWith("\\n", i) -> {
                builder.append("\n"); i += 2
            }
            s.startsWith("\\t", i) -> {
                builder.append("    "); i += 2
            }
            s[i] == '\n' -> {
                builder.append("\n"); i++
            }
            s[i] == '\t' -> {
                builder.append("    "); i++
            }
            s.startsWith("**", i) -> {
                val end = s.indexOf("**", i + 2)
                if (end > i + 2) {
                    builder.withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        ovParseInto(this, s.substring(i + 2, end), values, carrierName)
                    }
                    i = end + 2
                } else {
                    builder.append(s[i]); i++
                }
            }
            s[i] == '*' -> {
                val end = s.indexOf('*', i + 1)
                if (end > i + 1) {
                    builder.withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        ovParseInto(this, s.substring(i + 1, end), values, carrierName)
                    }
                    i = end + 1
                } else {
                    builder.append(s[i]); i++
                }
            }
            s.startsWith("~~", i) -> {
                val end = s.indexOf("~~", i + 2)
                if (end > i + 2) {
                    builder.withStyle(
                        SpanStyle(textDecoration = TextDecoration.LineThrough)
                    ) {
                        ovParseInto(this, s.substring(i + 2, end), values, carrierName)
                    }
                    i = end + 2
                } else {
                    builder.append(s[i]); i++
                }
            }
            s.startsWith("__", i) -> {
                val end = s.indexOf("__", i + 2)
                if (end > i + 2) {
                    builder.withStyle(
                        SpanStyle(textDecoration = TextDecoration.Underline)
                    ) {
                        ovParseInto(this, s.substring(i + 2, end), values, carrierName)
                    }
                    i = end + 2
                } else {
                    builder.append(s[i]); i++
                }
            }
            s[i] == '`' -> {
                val end = s.indexOf('`', i + 1)
                if (end > i + 1) {
                    builder.withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) {
                        ovParseInto(this, s.substring(i + 1, end), values, carrierName)
                    }
                    i = end + 1
                } else {
                    builder.append(s[i]); i++
                }
            }
            s.startsWith("[number]", i) -> {
                builder.append(values["number"]?.ifBlank { null } ?: "12")
                i += "[number]".length
            }
            s[i] == '[' -> {
                val m = ovColorRe.matchAt(s, i) ?: ovColorRe2.matchAt(s, i)
                if (m != null) {
                    val color = ovParseHexColor("#" + m.groupValues[2], Color.White)
                    builder.withStyle(SpanStyle(color = color)) {
                        ovParseInto(this, m.groupValues[1], values, carrierName)
                    }
                    i += m.value.length
                } else {
                    builder.append(s[i]); i++
                }
            }
            s[i] == '{' -> {
                val m = ovBgRe.matchAt(s, i)
                if (m != null) {
                    val bg = ovParseHexColor("#" + m.groupValues[2], Color.DarkGray)
                    val lum = 0.299f * bg.red + 0.587f * bg.green + 0.114f * bg.blue
                    builder.withStyle(
                        SpanStyle(
                            background = bg,
                            color = if (lum > 0.6f) Color.Black else Color.White,
                        )
                    ) {
                        ovParseInto(this, m.groupValues[1], values, carrierName)
                    }
                    i += m.value.length
                } else {
                    builder.append(s[i]); i++
                }
            }
            else -> {
                val key = ovPlaceholderKeys.firstOrNull { s.startsWith(it, i) }
                if (key != null) {
                    builder.append(
                        values[key]?.takeIf { it.isNotBlank() }
                            ?: ovSampleValue(key, carrierName)
                    )
                    i += key.length
                } else {
                    builder.append(s[i]); i++
                }
            }
        }
    }
}

/** 预览舞台：深色底（底色近透明时更深）+ 按当前模板/样式渲染的卡片。 */
@Composable
private fun OvPreviewCard(
    template: String,
    draft: OvWorkshopDraft,
    values: Map<String, String>,
    carrierName: String,
    stateLabel: String,
) {
    val bgColor = ovParseHexColor(draft.bg, Color(0xE6101626))
    val fgColor = ovParseHexColor(draft.fg, Color.White)
    val stage = if (bgColor.alpha < 0.35f) Color(0xFF05070D) else Color(0xFF141A24)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(stage)
            .padding(14.dp),
    ) {
        Text(
            "实时预览 · $stateLabel",
            fontSize = 12.sp,
            color = Color(0xFF94A3B8),
            maxLines = 1,
        )
        Spacer(Modifier.height(10.dp))
        Box(
            Modifier
                .alpha(draft.opacity.coerceIn(0.2f, 1f))
                .clip(RoundedCornerShape(draft.radius.coerceIn(0, 40).dp))
                .background(bgColor)
                .then(
                    if (draft.border) {
                        Modifier.border(
                            1.dp,
                            Color.White.copy(alpha = 0.35f),
                            RoundedCornerShape(draft.radius.coerceIn(0, 40).dp),
                        )
                    } else {
                        Modifier
                    }
                )
                .padding(draft.padding.coerceIn(0, 24).dp),
        ) {
            if (template.isBlank()) {
                Text(
                    "（模板为空）",
                    fontSize = draft.fontSize.coerceIn(8, 30).sp,
                    color = fgColor.copy(alpha = 0.6f),
                )
            } else {
                Text(
                    ovRenderTemplate(template, values, carrierName),
                    fontSize = draft.fontSize.coerceIn(8, 30).sp,
                    lineHeight = (draft.fontSize * 1.4f * draft.lineSpacing).sp,
                    color = fgColor,
                )
            }
        }
    }
}

@Composable
private fun OvSectionLabel(text: String) {
    Text(text, fontSize = 13.sp, color = TextSub, maxLines = 1)
}

@Composable
private fun OvChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) Teal else SoftColor.copy(alpha = 0.55f))
            .border(1.dp, if (selected) Teal else BorderColor, RoundedCornerShape(50))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) Color.White else TextMain,
            maxLines = 1,
        )
    }
}

@Composable
private fun OvStepperRow(
    label: String,
    valueText: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 14.sp, color = TextMain, modifier = Modifier.weight(1f))
        OvChip("−", selected = false, onClick = onMinus)
        Spacer(Modifier.width(8.dp))
        Text(
            valueText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            color = TextMain, maxLines = 1,
            modifier = Modifier.widthIn(min = 44.dp),
        )
        Spacer(Modifier.width(8.dp))
        OvChip("+", selected = false, onClick = onPlus)
    }
}

/**
 * 悬浮窗文案与样式工坊：约 94% 高底部抽屉。
 * 顶部实时预览，三态（收起/展开/微胶囊）各编各的模板，格式与变量
 * 一键插入光标处，外观参数即时预览。底部「保存并启用」整套保存并
 * 开自定义；「完成（不保存）」/✕/点遮罩在有未保存修改时先确认放弃。
 */
@Composable
private fun OverlayWorkshopDialog(
    initial: OvWorkshopDraft,
    values: Map<String, String>,
    carrierName: String,
    saving: Boolean,
    onClose: () -> Unit,
    onSave: (OvWorkshopDraft) -> Unit,
) {
    val context = LocalContext.current
    var tab by remember { mutableStateOf(0) } // 0 收起 1 展开 2 微胶囊
    var tfCollapsed by remember {
        mutableStateOf(TextFieldValue(initial.collapsed, TextRange(initial.collapsed.length)))
    }
    var tfExpanded by remember {
        mutableStateOf(TextFieldValue(initial.expanded, TextRange(initial.expanded.length)))
    }
    var tfCapsule by remember {
        mutableStateOf(TextFieldValue(initial.capsule, TextRange(initial.capsule.length)))
    }
    var fontSize by remember { mutableStateOf(initial.fontSize) }
    var padding by remember { mutableStateOf(initial.padding) }
    var radius by remember { mutableStateOf(initial.radius) }
    var bgText by remember { mutableStateOf(initial.bg) }
    var fgText by remember { mutableStateOf(initial.fg) }
    var opacity by remember { mutableStateOf(initial.opacity) }
    var lineSpacing by remember { mutableStateOf(initial.lineSpacing) }
    var border by remember { mutableStateOf(initial.border) }
    var confirmDiscard by remember { mutableStateOf(false) }

    fun currentDraft() = OvWorkshopDraft(
        collapsed = tfCollapsed.text,
        expanded = tfExpanded.text,
        capsule = tfCapsule.text,
        fontSize = fontSize,
        padding = padding,
        radius = radius,
        bg = bgText,
        fg = fgText,
        opacity = opacity,
        lineSpacing = lineSpacing,
        border = border,
    )
    val initialSnapshot = remember { initial.toString() }
    fun attemptClose() {
        if (currentDraft().toString() != initialSnapshot) {
            confirmDiscard = true
        } else {
            onClose()
        }
    }
    fun curTf(): TextFieldValue = when (tab) {
        0 -> tfCollapsed
        1 -> tfExpanded
        else -> tfCapsule
    }
    fun setTf(v: TextFieldValue) {
        when (tab) {
            0 -> tfCollapsed = v
            1 -> tfExpanded = v
            else -> tfCapsule = v
        }
    }
    // 在光标处插入（有选区则替换选区）；selStart>=0 时选中插入片段内
    // 的占位文字（如「文字」），方便直接打字替换。
    fun insert(snippet: String, selStart: Int = -1, selLen: Int = 0) {
        val tf = curTf()
        val start = tf.selection.start.coerceIn(0, tf.text.length)
        val end = tf.selection.end.coerceIn(start, tf.text.length)
        val newText = tf.text.substring(0, start) + snippet + tf.text.substring(end)
        val cursor = if (selStart >= 0) {
            TextRange(start + selStart, start + selStart + selLen)
        } else {
            TextRange(start + snippet.length)
        }
        setTf(TextFieldValue(newText, cursor))
    }
    fun toast(msg: String) {
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("放弃未保存修改？") },
            text = { Text("工坊里有还没保存的修改，关闭后不会生效。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDiscard = false
                    onClose()
                }) { Text("放弃并关闭", color = TealDark) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) {
                    Text("继续编辑", color = TextSub)
                }
            },
        )
    }

    Dialog(
        onDismissRequest = { attemptClose() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val view = LocalView.current
        val dark = LiveTheme.palette.dark
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window
                ?.setDimAmount(if (dark) 0.64f else 0.38f)
        }
        val sheetHeight = (LocalConfiguration.current.screenHeightDp * 0.94f).dp
        val tabLabels = listOf("收起风格", "展开风格", "微胶囊风格")
        Box(
            Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { attemptClose() },
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .height(sheetHeight)
                    .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    .background(CardColor)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { /* 点工坊内部不关闭 */ }
                    .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(bottom = 10.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "悬浮窗文案与样式工坊",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextMain,
                            maxLines = 1,
                        )
                        Text(
                            "编辑三态模板、一键插入变量、调节字号透明圆角",
                            fontSize = 12.sp,
                            color = TextSub,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Box(
                        Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(BorderColor)
                            .clickable { attemptClose() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("✕", color = TextSub, fontSize = 20.sp)
                    }
                }
                Column(
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                ) {
                    OvPreviewCard(
                        template = curTf().text,
                        draft = currentDraft(),
                        values = values,
                        carrierName = carrierName,
                        stateLabel = tabLabels[tab],
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        tabLabels.forEachIndexed { idx, label ->
                            OvChip(
                                label,
                                selected = tab == idx,
                                modifier = Modifier.weight(1f),
                            ) { tab = idx }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = curTf(),
                        onValueChange = { setTf(it) },
                        placeholder = { Text("编辑${tabLabels[tab]}模板") },
                        minLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    Note(
                        "样式：[文字](#38BDF8) 彩字、{标签}(#0EA5E9) 底色块、" +
                            "**粗体**、*斜体*、`等宽`、__下划线__、~~删除线~~；" +
                            "\\n 换行，\\t 分栏。"
                    )
                    Spacer(Modifier.height(10.dp))
                    OvSectionLabel("格式快捷插入")
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OvChip("蓝色字", false) { insert("[文字](#38BDF8)", 1, 2) }
                        OvChip("红色字", false) { insert("[文字](#F87171)", 1, 2) }
                        OvChip("绿色字", false) { insert("[文字](#4ADE80)", 1, 2) }
                        OvChip("底色块", false) { insert("{标签}(#0EA5E9)", 1, 2) }
                        OvChip("粗体", false) { insert("**粗体**", 2, 2) }
                        OvChip("等宽", false) { insert("`等宽`", 1, 2) }
                        OvChip("下划线", false) { insert("__下划线__", 2, 3) }
                        OvChip("分栏 \\t", false) { insert("\\t") }
                        OvChip("换行 \\n", false) { insert("\\n") }
                    }
                    Spacer(Modifier.height(12.dp))
                    OvSectionLabel("变量一键插入（点选插入光标处）")
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(
                            "通余 g1" to "g1",
                            "总量 g2" to "g2",
                            "已耗 c" to "c",
                            "定向 f" to "f",
                            "定向总量 f2" to "f2",
                            "时间 t2" to "t2",
                            "日期 t1" to "t1",
                            "卡名" to "卡名",
                            "余额 m" to "m",
                            "套餐 p" to "p",
                            "查询次数 [number]" to "[number]",
                        ).forEach { (label, ph) ->
                            OvChip(label, false) { insert(ph) }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GhostAction(
                            text = "粘贴",
                            enabled = true,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val clip = try {
                                    OverlayBridge(context).readClipboard()
                                } catch (e: Exception) {
                                    ""
                                }
                                if (clip.isBlank()) {
                                    toast("剪贴板是空的")
                                } else {
                                    insert(
                                        clip.replace("\n", "\\n")
                                            .replace("\t", "\\t")
                                    )
                                    toast("已粘贴到光标处")
                                }
                            },
                        )
                        GhostAction(
                            text = "复制",
                            enabled = true,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val ok = try {
                                    OverlayBridge(context).writeClipboard(curTf().text)
                                } catch (e: Exception) {
                                    false
                                }
                                toast(if (ok) "已复制当前模板" else "复制失败")
                            },
                        )
                        GhostAction(
                            text = "恢复默认",
                            enabled = true,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val def = when (tab) {
                                    0 -> ovNeonPreset.collapsed
                                    1 -> ovNeonPreset.expanded
                                    else -> ovNeonPreset.capsule
                                }
                                setTf(TextFieldValue(def, TextRange(def.length)))
                                toast("已恢复${tabLabels[tab]}默认模板")
                            },
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "外观参数",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextMain,
                    )
                    Spacer(Modifier.height(10.dp))
                    OvStepperRow(
                        label = "字号",
                        valueText = "$fontSize",
                        onMinus = { fontSize = (fontSize - 1).coerceIn(8, 30) },
                        onPlus = { fontSize = (fontSize + 1).coerceIn(8, 30) },
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(10, 12, 14, 18, 24).forEach { v ->
                            OvChip("$v", selected = fontSize == v) { fontSize = v }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    OvSectionLabel("行间距")
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0.85f, 1.0f, 1.2f, 1.4f).forEach { v ->
                            OvChip(
                                if (v == 1.0f) "1.0" else v.toString(),
                                selected = lineSpacing == v,
                            ) { lineSpacing = v }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    OvSectionLabel("圆角")
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0, 8, 14, 22).forEach { v ->
                            OvChip("$v", selected = radius == v) { radius = v }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    OvSectionLabel("底色预设")
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        listOf(
                            "磨砂黑" to "#EB101216",
                            "全透明" to "#00000000",
                            "轻黑透" to "#4D000000",
                            "深夜蓝" to "#E60B1B3A",
                            "暗夜绿" to "#E6062E1F",
                            "霓虹紫" to "#E62A0A4A",
                        ).forEach { (name, hex) ->
                            val selected =
                                ovNormalizeHex(bgText, "") == hex
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.clickable { bgText = hex },
                            ) {
                                Box(
                                    Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            if (hex == "#00000000") {
                                                SoftColor
                                            } else {
                                                ovParseHexColor(hex, Color.DarkGray)
                                            }
                                        )
                                        .border(
                                            if (selected) 2.dp else 1.dp,
                                            if (selected) Teal else BorderColor,
                                            RoundedCornerShape(10.dp),
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (hex == "#00000000") {
                                        Text("透", fontSize = 13.sp, color = TextSub)
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    name,
                                    fontSize = 11.sp,
                                    color = if (selected) TealDark else TextSub,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TrafficField(
                            label = "底色 HEX",
                            value = bgText,
                            onValueChange = { v ->
                                bgText = v.filter {
                                    it == '#' || it.isDigit() ||
                                        it in 'a'..'f' || it in 'A'..'F'
                                }.take(9).uppercase()
                            },
                            placeholder = "#E6101626",
                            modifier = Modifier.weight(1f),
                        )
                        TrafficField(
                            label = "字色 HEX",
                            value = fgText,
                            onValueChange = { v ->
                                fgText = v.filter {
                                    it == '#' || it.isDigit() ||
                                        it in 'a'..'f' || it in 'A'..'F'
                                }.take(9).uppercase()
                            },
                            placeholder = "#FFFFFF",
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    OvStepperRow(
                        label = "内边距",
                        valueText = "$padding",
                        onMinus = { padding = (padding - 1).coerceIn(0, 24) },
                        onPlus = { padding = (padding + 1).coerceIn(0, 24) },
                    )
                    OvSwitchRow(
                        title = "玻璃边框",
                        subtitle = "卡片边缘一圈高光描边",
                        checked = border,
                    ) { border = it }
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "整体不透明度",
                            fontSize = 14.sp,
                            color = TextMain,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "${(opacity * 100).roundToInt()}%",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextMain,
                            maxLines = 1,
                        )
                    }
                    Slider(
                        value = opacity,
                        onValueChange = { opacity = it },
                        valueRange = 0.2f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = Teal,
                            activeTrackColor = Teal,
                            inactiveTrackColor = BorderColor,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostAction(
                        text = "完成（不保存）",
                        enabled = !saving,
                        modifier = Modifier.weight(1f),
                        onClick = { attemptClose() },
                    )
                    PrimaryAction(
                        text = if (saving) "保存中…" else "保存并启用",
                        enabled = !saving,
                        modifier = Modifier.weight(1f),
                        onClick = { onSave(currentDraft()) },
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------- 共用小件

@Composable
private fun LoadingCard() {
    WhiteCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(color = Teal, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text("正在读取…", color = TextSub)
        }
    }
}

@Composable
private fun Pill(text: String, green: Boolean) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (green) SoftColor else SoftColor)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text,
            fontSize = 12.sp,
            color = if (green) TealDark else TextSub,
            maxLines = 1,
        )
    }
}

@Composable
private fun Note(text: String) {
    Text(text, fontSize = 13.sp, color = TextSub, lineHeight = 18.sp)
}

@Composable
private fun ErrorBox(text: String) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFFFDECEA))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(text, fontSize = 13.sp, color = Color(0xFFC62828), lineHeight = 18.sp)
    }
}

@Composable
private fun CollapseHeader(
    title: String,
    pillText: String,
    pillGreen: Boolean,
    open: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onToggle() }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = TextMain,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Pill(pillText, pillGreen)
        Spacer(Modifier.width(8.dp))
        Text(if (open) "▾" else "▸", color = TextSub, fontSize = 16.sp)
    }
}

@Composable
private fun PrimaryAction(
    text: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        colors = ButtonDefaults.buttonColors(containerColor = Teal),
    ) {
        Text(text, maxLines = 1)
    }
}

@Composable
private fun GhostAction(
    text: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
    ) {
        Text(text, color = if (enabled) TealDark else TextSub, maxLines = 1)
    }
}

@Composable
private fun TrafficField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    password: Boolean = false,
    numeric: Boolean = false,
    decimal: Boolean = false,
    maxLength: Int? = null,
    minLines: Int = 1,
) {
    Column(modifier) {
        Text(
            label,
            fontSize = 13.sp,
            color = TextSub,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = value,
            onValueChange = { v ->
                var s = v
                if (numeric) s = s.filter { it.isDigit() }
                if (decimal) s = s.filter { it.isDigit() || it == '.' }
                if (maxLength != null) s = s.take(maxLength)
                onValueChange(s)
            },
            placeholder = {
                Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            singleLine = minLines == 1,
            minLines = minLines,
            visualTransformation = if (password) {
                PasswordVisualTransformation()
            } else {
                VisualTransformation.None
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = when {
                    password && numeric -> KeyboardType.NumberPassword
                    password -> KeyboardType.Password
                    numeric -> KeyboardType.Number
                    decimal -> KeyboardType.Decimal
                    else -> KeyboardType.Text
                }
            ),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

// ---------------------------------------------------------------- 运营商汇总区

/** 运营商下拉（与 Web 壳 carrierToggle 同款位置：汇总卡右上角）。 */
@Composable
private fun CarrierSelect(carrier: String, onCarrierChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Box(
            Modifier
                .clip(RoundedCornerShape(50))
                .background(SoftColor)
                .clickable { open = true }
                .padding(horizontal = 12.dp, vertical = 9.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                (if (carrier == "telecom") "电信" else "联通") + " ▾",
                fontSize = 14.sp,
                color = TextMain,
                maxLines = 1,
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            listOf("unicom" to "联通", "telecom" to "电信").forEach { (key, label) ->
                DropdownMenuItem(
                    text = { Text(label) },
                    onClick = {
                        open = false
                        if (key != carrier) onCarrierChange(key)
                    },
                )
            }
        }
    }
}

@Composable
private fun CarrierSummary(
    title: String,
    carrier: String,
    onCarrierChange: (String) -> Unit,
    subtitle: String,
    error: String,
    queried: String,
    cur: JSONObject?,
    prev: JSONObject?,
    first: JSONObject?,
    genSub: String,
    freeSub: String,
    balance: String,
    extraLine: String?,
    note: String?,
    queryBusy: Boolean,
    anyBusy: Boolean,
    onQuery: () -> Unit,
    onReset: () -> Unit,
) {
    WhiteCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextMain,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    subtitle,
                    fontSize = 13.sp,
                    color = TextSub,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            CarrierSelect(carrier, onCarrierChange)
            Spacer(Modifier.width(8.dp))
            PrimaryAction(
                text = if (queryBusy) "查询中…" else "查询",
                enabled = !anyBusy,
                onClick = onQuery,
            )
            Spacer(Modifier.width(8.dp))
            GhostAction(text = "重置", enabled = !anyBusy, onClick = onReset)
        }
        if (error.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            ErrorBox(error)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        TrafficTile(
            label = "已用通用流量",
            value = cur?.let { ucFmt(it.optDouble("general_used", 0.0)) } ?: "—",
            sub = genSub.ifBlank { "暂无数据" },
            modifier = Modifier.weight(1f),
        )
        TrafficTile(
            label = "已用定向流量",
            value = cur?.let { ucFmt(it.optDouble("free_used", 0.0)) } ?: "—",
            sub = freeSub.ifBlank { "暂无数据" },
            modifier = Modifier.weight(1f),
        )
    }
    WhiteCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "流量监控",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextMain,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            Pill(if (queried.isBlank()) "运行 —" else "运行 · $queried", green = false)
        }
        Spacer(Modifier.height(14.dp))
        DeltaBlock("本次查询的流量", cur, prev)
        Spacer(Modifier.height(12.dp))
        DeltaBlock("首次查询流量", cur, first)
        if (balance.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("可用余额：", fontSize = 14.sp, color = TextMain)
                Text(
                    "¥$balance",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = TealDark,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!extraLine.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                extraLine,
                fontSize = 14.sp,
                color = TextMain,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!note.isNullOrBlank()) {
            Spacer(Modifier.height(10.dp))
            Note(note)
        }
    }
}

@Composable
private fun TrafficTile(label: String, value: String, sub: String, modifier: Modifier) {
    WhiteCard(modifier) {
        Text(label, fontSize = 13.sp, color = TextSub, maxLines = 1)
        Spacer(Modifier.height(6.dp))
        Text(
            value,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = TextMain,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            sub,
            fontSize = 12.sp,
            color = TextSub,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DeltaBlock(title: String, cur: JSONObject?, base: JSONObject?) {
    Column {
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextSub)
        Spacer(Modifier.height(4.dp))
        if (cur == null || base == null) {
            Text("暂无数据", fontSize = 14.sp, color = TextSub)
        } else {
            val g = max(
                0.0,
                cur.optDouble("general_used", 0.0) - base.optDouble("general_used", 0.0)
            )
            val f = max(
                0.0,
                cur.optDouble("free_used", 0.0) - base.optDouble("free_used", 0.0)
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("通用 ", fontSize = 14.sp, color = TextSub)
                Text(
                    ucFmt(g),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextMain,
                    maxLines = 1,
                )
                Spacer(Modifier.width(16.dp))
                Text("定向 ", fontSize = 14.sp, color = TextSub)
                Text(
                    ucFmt(f),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextMain,
                    maxLines = 1,
                )
            }
        }
    }
}

// ---------------------------------------------------------------- 格式化工具

/**
 * 流量格式两壳统一：B 不带小数，其余单位固定 2 位小数，单位到 TB
 * （与 Web fmtBytes 一致）。接口流量单位为 MB，先换算字节。
 * 不复用 NativeActivity.fmtBytes（那处 >=100 时 1 位小数，待主代理统一）。
 */
private fun ucFmt(mb: Double): String {
    var v = (max(0.0, mb) * 1048576.0).roundToLong().toDouble()
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var i = 0
    while (v >= 1024 && i < units.size - 1) {
        v /= 1024
        i++
    }
    return if (i == 0) {
        String.format(Locale.US, "%.0f %s", v, units[i])
    } else {
        String.format(Locale.US, "%.2f %s", v, units[i])
    }
}

/** 与旧版 ucTime 一致：秒级时间戳 → MM-dd HH:mm，未查询返回空串。 */
private fun ucTime(ts: Long): String {
    if (ts <= 0) return ""
    return SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(ts * 1000))
}

/**
 * 余额 / 语音等字段旧版按 JS 真值判断是否展示（0 / 空不展示），
 * 且可能是字符串或数字，这里统一转文本。
 */
private fun jsonText(d: JSONObject?, name: String, zeroAsBlank: Boolean = true): String {
    if (d == null || !d.has(name) || d.isNull(name)) return ""
    val v = d.opt(name) ?: return ""
    if (zeroAsBlank && v is Number && v.toDouble() == 0.0) return ""
    return v.toString().trim()
}

/** 流量通知数值字段转输入框文本：整数不带小数点（与旧版 JS 数字展示一致）。 */
private fun numText(d: JSONObject, name: String, fallback: String): String {
    if (!d.has(name) || d.isNull(name)) return fallback
    val v = d.optDouble(name, Double.NaN)
    if (v.isNaN()) return fallback
    return if (v == v.toLong().toDouble()) v.toLong().toString() else v.toString()
}
