package com.mihomobox.app.nativeui

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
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
 * 流量监控（联通 / 电信），移植自旧版界面 的 renderUnicom / renderTelecom /
 * overlayCardHtml。接口、请求字段、展示字段与旧版一一对应，不新增接口。
 * 凭据只经本机后端接口提交：密码输入框掩码、登录成功后清空密码 / 验证码
 * 输入框，不写日志。联通 AppID 与 token_online 登录成功后自动填写保存，
 * 界面只显脱敏 AppID 与「已保存」状态，不回显 token 值。
 * 流量通知启停走同一个原生桥 OverlayBridge。齿轮抽屉内含原版
 * 查询间隔（分钟）与通知模板；
 * 通知栏只一条「流量通知」，无悬浮窗。后端契约 GET/PUT /api/unicom/overlay。
 */
@Composable
fun TrafficPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // 运营商选择：后端 overlay.carrier 为准（/api/unicom/overlay），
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

    var ucLoginOpen by remember { mutableStateOf(false) }
    var tcCredOpen by remember { mutableStateOf(false) }
    var overlayOpen by remember { mutableStateOf(false) }
    var showUcReset by remember { mutableStateOf(false) }

    // 联通本地登录表单（直连官方接口，AppID 本机自动生成复用）
    // 联通官方图形/身份验证（loginRisk 验证页）：后端回 need_verification 时
    // 内嵌官方页，用户完成验证拿到 resultToken 后重发原请求。
    var ucVerify by remember { mutableStateOf<JSONObject?>(null) }
    var ucVerifyAction by remember { mutableStateOf("password") }
    var ucVerifyMobile by remember { mutableStateOf("") }
    var ucVerifyRounds by remember { mutableStateOf(0) }
    var ucLoginMobile by remember { mutableStateOf("") }
    var ucLoginPassword by remember { mutableStateOf("") }
    var ucLoginCode by remember { mutableStateOf("") }
    // 电信账号表单
    var tcPhone by remember { mutableStateOf("") }
    var tcPassword by remember { mutableStateOf("") }
    var tcCode by remember { mutableStateOf("") }
    // 流量通知表单（契约 GET/PUT /api/unicom/overlay）。
    // 更新逻辑：通知每分钟刷新文字（对齐分钟边界），运营商数据按查询间隔
    // （分钟，默认 5，1-1440）到期才重查。
    var ovIntervalMin by remember { mutableStateOf(5) }
    var ovIntervalText by remember { mutableStateOf("5") }
    var ovTemplate by remember { mutableStateOf("时: t2\n剩: g1\n耗: c\n免: f") }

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

    // 联通登录/发码：官方要求验证时弹官方验证页，验证后带
    // verification_id + result_token 重发（后端复用原请求密文，
    // 前端不再传密码）。最多走 2 轮验证，避免反复触发风控。
    suspend fun doUcLogin(
        action: String,
        mobile: String,
        secret: String?,
        verifyId: String?,
        resultToken: String?,
        rounds: Int,
    ) {
        val body = JSONObject().put("mobile", mobile)
        if (verifyId != null) {
            body.put("verification_id", verifyId).put("result_token", resultToken ?: "")
        } else if (action == "sms") {
            body.put("code", secret ?: "")
        } else {
            body.put("password", secret ?: "")
        }
        val res = Api.request(
            "POST",
            if (action == "sms") "/api/unicom/login/sms" else "/api/unicom/login/password",
            body,
            60_000,
        )
        if (res.optBoolean("need_verification")) {
            if (rounds >= 2) {
                toast("联通仍要求身份验证，请先在「中国联通」App 完成验证再试", long = true)
                return
            }
            ucVerifyAction = action
            ucVerifyMobile = mobile
            ucVerifyRounds = rounds + 1
            ucVerify = res.optJSONObject("verification")
            toast("请完成联通官方图形验证", long = true)
            return
        }
        unicom = res
        ucLoginPassword = ""
        ucLoginCode = ""
        toast("登录成功")
    }

    suspend fun doUcSmsSend(
        mobile: String,
        verifyId: String?,
        resultToken: String?,
        rounds: Int,
    ) {
        val body = JSONObject().put("mobile", mobile)
        if (verifyId != null) {
            body.put("verification_id", verifyId).put("result_token", resultToken ?: "")
        }
        val res = Api.request("POST", "/api/unicom/login/sms/send", body, 60_000)
        if (res.optBoolean("need_verification")) {
            if (rounds >= 2) {
                toast("联通仍要求身份验证，请先在「中国联通」App 完成验证再试", long = true)
                return
            }
            ucVerifyAction = "send"
            ucVerifyMobile = mobile
            ucVerifyRounds = rounds + 1
            ucVerify = res.optJSONObject("verification")
            toast("请完成联通官方图形验证", long = true)
            return
        }
        toast(res.optString("message", "验证码已发送"), long = true)
    }

    fun refreshBridge() {
        try {
            val bridge = OverlayBridge(context)
            overlayRunning = bridge.running()
        } catch (e: Exception) {
            // 桥不可用时保持上次状态，启动时再报错提示
        }
    }

    fun syncOverlayForm(r: JSONObject) {
        ovIntervalMin = ovOptNum(r, "interval_min", 5.0).roundToInt().coerceIn(1, 1440)
        ovIntervalText = ovIntervalMin.toString()
        // 后端存的是真实换行，输入框里反转成字面 \n 显示（与 旧版界面一致）
        ovTemplate = r.optString("template", "")
            .ifBlank { "时: t2\\n剩: g1\\n耗: c\\n免: f" }
            .replace("\n", "\\n")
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
                    val localBefore = carrier
                    carrier = remote
                    prefs.edit().putString("mihomo-carrier", remote).apply()
                    // 本地与后端不一致才回写 ui-prefs；一致时进页不写，
                    // 避免每次进流量页都递增写代次、失效各页缓存。
                    if (localBefore != remote) try {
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
    // 运营商、查询间隔（分钟）、通知模板。
    // enabled（服务启停）不提交。
    suspend fun saveOverlay() {
        val body = JSONObject()
        body.put("carrier", carrier)
        body.put("interval_min", ovIntervalMin.coerceIn(1, 1440))
        // 输入的字面换行标记转成真实换行再存（与 旧版界面一致）
        if (ovTemplate.isNotEmpty()) {
            body.put("template", ovTemplate.replace("\\n", "\n"))
        }
        val r = Api.request("PUT", "/api/unicom/overlay", body)
        overlay = r
        syncOverlayForm(r)
        // 服务运行中时立即套用新模板
        try {
            OverlayBridge(context).refresh()
        } catch (e: Exception) {
            // 刷新失败下轮轮询仍会套用
        }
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
    // 抽屉打开期间轮询服务运行状态（只读本地 volatile 标志、无网络；
    // 退后台仍停，省每秒唤醒）。
    val foreground = rememberAppForeground()
    LaunchedEffect(overlayOpen, foreground) {
        while (overlayOpen && foreground) {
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
            // 底部留齿轮按钮高度，最后一张卡不被齿轮遮住
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 92.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 顶部：返回 + 标题
        Row(verticalAlignment = Alignment.CenterVertically) {
            // 返回键与 旧版 .round-btn / 原生子页一致：38dp 圆形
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

                // 本地登录（直连联通官方接口，不经第三方；AppID 本机自动生成）
                WhiteCard {
                    CollapseHeader(
                        title = "本地登录",
                        pillText = if (d.optBoolean("configured")) "已登录" else "未登录",
                        pillGreen = d.optBoolean("configured"),
                        open = ucLoginOpen,
                        onToggle = { ucLoginOpen = !ucLoginOpen },
                    )
                    if (ucLoginOpen) {
                        Spacer(Modifier.height(12.dp))
                        Note(
                            "手机号 + 服务密码（或短信验证码）直连联通官方接口登录，" +
                                "凭据只保存在本机，不经任何第三方服务器。AppID 由本机" +
                                "自动生成并固定复用，登录成功后自动填写并保存 AppID 与 " +
                                "token_online，无需手动填写；Cookie 过期后自动刷新。" +
                                "官方要求图形验证时会在这里弹出联通官方验证页，完成验证后自动继续登录。"
                        )
                        Spacer(Modifier.height(8.dp))
                        // 自动填写状态：AppID 只显后端脱敏值，token 只显已保存
                        Note(
                            "AppID：" +
                                if (d.optBoolean("has_appid")) {
                                    "已自动填写（" + d.optString("appid", "") + "）"
                                } else {
                                    "登录后自动生成"
                                } +
                                " · token_online：" +
                                if (d.optBoolean("has_token")) {
                                    "已保存（自动填写）"
                                } else {
                                    "登录后自动保存"
                                } +
                                if (d.optString("phone", "").isNotBlank()) {
                                    " · 手机号 " + d.optString("phone", "")
                                } else {
                                    ""
                                } +
                                when {
                                    d.optBoolean("cookie_fresh") -> " · 登录态有效"
                                    d.optBoolean("has_token") -> " · 下次查询会自动登录"
                                    else -> ""
                                }
                        )
                        Spacer(Modifier.height(12.dp))
                        TrafficField(
                            label = "手机号",
                            value = ucLoginMobile,
                            onValueChange = { ucLoginMobile = it },
                            placeholder = "11 位联通手机号",
                            numeric = true,
                            maxLength = 11,
                        )
                        Spacer(Modifier.height(12.dp))
                        TrafficField(
                            label = "服务密码",
                            value = ucLoginPassword,
                            onValueChange = { ucLoginPassword = it },
                            placeholder = "联通服务密码（不保存）",
                            password = true,
                        )
                        Spacer(Modifier.height(14.dp))
                        PrimaryAction(
                            text = if (busy == "ucPwdLogin") "登录中…" else "服务密码登录并查询",
                            enabled = busy == null,
                            onClick = {
                                val mobile = ucLoginMobile.trim()
                                val password = ucLoginPassword.trim()
                                if (mobile.length != 11 || password.isEmpty()) {
                                    toast("请填写 11 位手机号和服务密码")
                                } else {
                                    launchBusy("ucPwdLogin") {
                                        try {
                                            doUcLogin("password", mobile, password, null, null, 0)
                                        } catch (e: Exception) {
                                            toast(friendlyError(e), long = true)
                                        }
                                    }
                                }
                            },
                        )
                        Spacer(Modifier.height(16.dp))
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TrafficField(
                                label = "短信验证码",
                                value = ucLoginCode,
                                onValueChange = { ucLoginCode = it },
                                placeholder = "6 位验证码",
                                numeric = true,
                                maxLength = 8,
                                modifier = Modifier.weight(1f),
                            )
                            GhostAction(
                                text = if (busy == "ucSmsSend") "发送中…" else "发送验证码",
                                enabled = busy == null,
                                onClick = {
                                    val mobile = ucLoginMobile.trim()
                                    if (mobile.length != 11) {
                                        toast("请先填写 11 位手机号")
                                    } else {
                                        launchBusy("ucSmsSend") {
                                            try {
                                                doUcSmsSend(mobile, null, null, 0)
                                            } catch (e: Exception) {
                                                toast(friendlyError(e), long = true)
                                            }
                                        }
                                    }
                                },
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        GhostAction(
                            text = if (busy == "ucSmsLogin") "登录中…" else "短信验证码登录并查询",
                            enabled = busy == null,
                            onClick = {
                                val mobile = ucLoginMobile.trim()
                                val code = ucLoginCode.trim()
                                if (mobile.length != 11 || code.isEmpty()) {
                                    toast("请填写 11 位手机号和短信验证码")
                                } else {
                                    launchBusy("ucSmsLogin") {
                                        try {
                                            doUcLogin("sms", mobile, code, null, null, 0)
                                        } catch (e: Exception) {
                                            toast(friendlyError(e), long = true)
                                        }
                                    }
                                }
                            },
                        )
                    }
                }

                // 联通官方图形/身份验证页（loginRisk）：验证信息直达联通，
                // 拿到 resultToken 后自动重发原登录/发码请求。
                ucVerify?.let { verify ->
                    UnicomVerifyDialog(
                        verification = verify,
                        onCancel = {
                            ucVerify = null
                            toast("已取消联通身份验证")
                        },
                        onResult = { resultToken ->
                            val verifyId = verify.optString("id")
                            val action = ucVerifyAction
                            val mobile = ucVerifyMobile
                            val rounds = ucVerifyRounds
                            ucVerify = null
                            launchBusy("ucVerify") {
                                try {
                                    if (action == "send") {
                                        doUcSmsSend(mobile, verifyId, resultToken, rounds)
                                    } else {
                                        doUcLogin(action, mobile, null, verifyId, resultToken, rounds)
                                    }
                                } catch (e: Exception) {
                                    toast(friendlyError(e), long = true)
                                }
                            }
                        },
                    )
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
    // 齿轮按键（与 旧版界面同款：58dp、圆角 18、主题色）：点按打开流量通知设置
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
    // 流量通知设置抽屉：齿轮点开。查询间隔（分钟）
    // + 通知模板 + 保存/启动停止。
    if (overlayOpen) {
        val carrierName = if (carrier == "telecom") "电信" else "联通"
        // 与 旧版界面 .modal 对齐：底部抽屉而非居中弹窗——贴底全宽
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
                    TrafficField(
                        label = "查询间隔（分钟）",
                        value = ovIntervalText,
                        onValueChange = { raw ->
                            val digits = raw.filter { it.isDigit() }.take(4)
                            ovIntervalText = digits
                            digits.toIntOrNull()?.let { parsed ->
                                ovIntervalMin = parsed.coerceIn(1, 1440)
                            }
                        },
                        placeholder = "5",
                        numeric = true,
                        maxLength = 4,
                    )
                    Spacer(Modifier.height(6.dp))
                    Note("通知每分钟刷新文字，运营商数据每 $ovIntervalMin 分钟查询一次。")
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
                        "占位符选联通显示联通、选电信显示电信：" +
                            "卡名 运营商 t1 日期 t2 时间 g1 通用剩余 g2 通用总量 " +
                            "c 通用已用 f 定向已用 f2 定向总量 m 余额 p 套餐名；" +
                            "\\n 换行。"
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
                                                // 与 旧版界面一致：停止失败忽略，继续同步后端开关
                                            }
                                            try {
                                                Api.request(
                                                    "POST", "/api/unicom/overlay/toggle",
                                                    JSONObject().put("enabled", false),
                                                )
                                            } catch (e: Exception) {
                                                // 与 旧版界面一致：开关同步失败忽略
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
                                                // 与 旧版界面一致：开关同步失败忽略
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
                                                toast("流量通知已启动")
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
                        "通知栏只一条「流量通知」：VPN 运行时停止按钮也在这条上，" +
                            "不再另出「运行中」通知。查询仍走本机 Go 后端，" +
                            "不会额外上传凭据。"
                    )
                }
            }
                }
            }
        }
    }

}

// ---------------------------------------------------------------- 流量通知设置小组件

private fun ovOptNum(r: JSONObject, name: String, fallback: Double): Double {
    if (!r.has(name) || r.isNull(name)) return fallback
    val v = r.optDouble(name, Double.NaN)
    return if (v.isNaN()) fallback else v
}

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

/** 运营商下拉（与 旧版界面 carrierToggle 同款位置：汇总卡右上角）。 */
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
 * 流量格式：B 不带小数，其余单位固定 2 位小数，单位到 TB
 * （与 旧版 fmtBytes 一致）。接口流量单位为 MB，先换算字节。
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

/**
 * 联通官方身份验证页（https://img.client.10010.com/loginRisk/index.html）。
 * 官方流程：把登录接口返回的完整上下文 postMessage 给验证页，用户在
 * 页内完成图形/滑块等验证后，页面 postMessage 回 code=0000 +
 * resultToken（0001 为取消，myLoad 为页面就绪需重发上下文）。
 * 只加载官方域名+路径，消息只认官方来源。
 */
@Composable
private fun UnicomVerifyDialog(
    verification: JSONObject,
    onCancel: () -> Unit,
    onResult: (String) -> Unit,
) {
    val url = verification.optString("url")
    val contextJson = verification.optJSONObject("context")?.toString() ?: "{}"
    val valid = url.startsWith("https://img.client.10010.com/loginRisk/index.html")
    Dialog(onDismissRequest = onCancel) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.White, RoundedCornerShape(16.dp))
                .padding(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("联通官方身份验证", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                TextButton(onClick = onCancel) { Text("取消验证") }
            }
            Note("此区域由中国联通提供，请按页面提示完成图形验证；验证信息直接提交给联通。")
            Spacer(Modifier.height(8.dp))
            if (!valid) {
                Note("联通返回的验证地址不合法，请先在「中国联通」App 完成验证再试。")
            } else {
                AndroidView(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(520.dp),
                    factory = { ctx ->
                        val mainHandler = Handler(Looper.getMainLooper())
                        var finished = false
                        val webView = WebView(ctx)
                        fun postContext() {
                            webView.evaluateJavascript(
                                "window.postMessage($contextJson,'https://img.client.10010.com')",
                                null,
                            )
                        }
                        val bridge = object {
                            @JavascriptInterface
                            fun onMessage(json: String) {
                                mainHandler.post {
                                    if (finished) return@post
                                    try {
                                        val data = JSONObject(json)
                                        when (data.optString("code")) {
                                            "myLoad" -> postContext()
                                            "0001" -> {
                                                finished = true
                                                onCancel()
                                            }
                                            "0000" -> {
                                                val token = data.optString("resultToken")
                                                if (token.isNotBlank()) {
                                                    finished = true
                                                    onResult(token)
                                                }
                                            }
                                        }
                                    } catch (e: Exception) {
                                        // 非 JSON 消息忽略
                                    }
                                }
                            }
                        }
                        webView.settings.javaScriptEnabled = true
                        webView.settings.domStorageEnabled = true
                        webView.addJavascriptInterface(bridge, "UcVerifyBridge")
                        webView.webViewClient = object : WebViewClient() {
                            // 只许官方验证域名内导航，桥不暴露给其它页面
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: android.webkit.WebResourceRequest?,
                            ): Boolean {
                                val host = request?.url?.host
                                return host != "img.client.10010.com"
                            }

                            override fun onPageFinished(view: WebView?, loadedUrl: String?) {
                                // 官方页向 parent postMessage；顶层 WebView 里
                                // parent 就是自身，监听 message 转给原生。
                                view?.evaluateJavascript(
                                    "window.addEventListener('message',function(e){" +
                                        "if(e.origin!=='https://img.client.10010.com')return;" +
                                        "try{UcVerifyBridge.onMessage(JSON.stringify(e.data));}catch(_){}" +
                                        "});",
                                    null,
                                )
                                postContext()
                            }
                        }
                        webView.loadUrl(url)
                        webView
                    },
                    onRelease = { view ->
                        view.stopLoading()
                        view.removeJavascriptInterface("UcVerifyBridge")
                        view.destroy()
                    },
                )
            }
        }
    }
}
