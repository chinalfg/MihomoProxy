package com.mihomobox.app.nativeui

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.mihomobox.app.OverlayBridge
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToLong

/**
 * 流量监控（联通 / 电信），移植自旧版 web/app.js 的 renderUnicom / renderTelecom /
 * overlayCardHtml。接口、请求字段、展示字段与旧版一一对应，不新增接口。
 * 凭据只经本机后端接口提交：密码 / token 输入框掩码、已存值不回显（仅显示
 * 「已保存」状态，联通 AppID 与手机号按旧版显示当前值），保存成功后清空
 * 密码 / token / 验证码输入框，不写日志。
 * 悬浮窗启停与权限走旧版同一个原生桥 OverlayBridge（旧版经 WebView JS 桥调用）。
 */
@Composable
fun TrafficPage(state: AppState, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // 运营商选择与旧版一致持久化（旧版 localStorage 的 mihomo-carrier）。
    val prefs = remember {
        context.getSharedPreferences("mihomo", Context.MODE_PRIVATE)
    }
    var carrier by remember {
        mutableStateOf(
            if (prefs.getString("mihomo-carrier", "unicom") == "telecom") "telecom" else "unicom"
        )
    }

    var unicom by remember { mutableStateOf<JSONObject?>(null) }
    var telecom by remember { mutableStateOf<JSONObject?>(null) }
    var overlay by remember { mutableStateOf<JSONObject?>(null) }
    var overlayPreview by remember { mutableStateOf("") }
    var overlayRunning by remember { mutableStateOf(false) }
    var overlayPerm by remember { mutableStateOf(true) }

    // 全局忙碌键：任一请求进行中禁用全部操作按钮，防重复点 / 并发冲突。
    var busy by remember { mutableStateOf<String?>(null) }

    var ucOnlineOpen by remember { mutableStateOf(false) }
    var ucCredOpen by remember { mutableStateOf(false) }
    var tcCredOpen by remember { mutableStateOf(false) }
    var overlayOpen by remember { mutableStateOf(false) }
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
    // 悬浮窗表单（默认值照旧版 overlayCardHtml，GET 成功后同步为已存值）
    var ovFont by remember { mutableStateOf("8") }
    var ovPad by remember { mutableStateOf("5") }
    var ovRadius by remember { mutableStateOf("5") }
    var ovInterval by remember { mutableStateOf("5") }
    var ovBg by remember { mutableStateOf("#0B1B3A") }
    var ovFg by remember { mutableStateOf("#35D07F") }
    var ovTemplate by remember { mutableStateOf("卡名\\n时: t2\\n剩: g1\\n耗: c\\n免: f") }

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
            overlayPerm = bridge.hasPermission()
        } catch (e: Exception) {
            // 桥不可用时保持上次状态，启动时再报错提示
        }
    }

    fun syncOverlayForm(r: JSONObject) {
        ovFont = numText(r, "font_size", "8")
        ovPad = numText(r, "padding", "5")
        ovRadius = numText(r, "radius", "5")
        ovInterval = numText(r, "interval_min", "5")
        ovBg = r.optString("bg_color", "#0B1B3A").ifBlank { "#0B1B3A" }
        ovFg = r.optString("fg_color", "#35D07F").ifBlank { "#35D07F" }
        // 后端存的是真实换行，输入框里反转成字面 \n 显示（与占位提示一致）
        ovTemplate = r.optString("template", "")
            .ifBlank { "卡名\\n时: t2\\n剩: g1\\n耗: c\\n免: f" }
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
            overlayPreview = r.optString("text", "")
            if (syncForm) syncOverlayForm(r)
        } catch (e: Exception) {
            overlay = null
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

    // 悬浮窗保存：字段拼装照旧版 saveOverlaySettings（解析不了的数字不发送，
    // 颜色 / 模板为空不发送）；interval_min 后端为整数，必须发整数。
    // padding / radius 例外：后端 PUT 用结构体零值判读，字段缺省会被解成 0
    // 并写入（>=0 即生效），留空光不提交仍会把边距/弧度清成 0；所以留空时
    // 回填上次 GET 到的已存值提交，效果才是「留空保留原值」。显式填 0 照常提交。
    suspend fun saveOverlay() {
        val body = JSONObject()
        body.put("carrier", carrier)
        ovFont.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { body.put("font_size", it) }
        val pad = ovPad.trim().toDoubleOrNull()?.takeIf { it.isFinite() }
            ?: overlay?.takeIf { it.has("padding") && !it.isNull("padding") }
                ?.optDouble("padding")?.takeIf { it.isFinite() }
        pad?.let { body.put("padding", it) }
        val radius = ovRadius.trim().toDoubleOrNull()?.takeIf { it.isFinite() }
            ?: overlay?.takeIf { it.has("radius") && !it.isNull("radius") }
                ?.optDouble("radius")?.takeIf { it.isFinite() }
        radius?.let { body.put("radius", it) }
        ovInterval.toIntOrNull()?.let { body.put("interval_min", it) }
        if (ovBg.trim().isNotEmpty()) body.put("bg_color", ovBg.trim())
        if (ovFg.trim().isNotEmpty()) body.put("fg_color", ovFg.trim())
        // 输入的字面 \n 转成真实换行再存，悬浮窗 TextView 才能分行显示
        if (ovTemplate.isNotEmpty()) {
            body.put("template", ovTemplate.replace("\\n", "\n"))
        }
        val r = Api.request("PUT", "/api/unicom/overlay", body)
        overlay = r
        overlayPreview = r.optString("text", "")
        syncOverlayForm(r)
    }

    LaunchedEffect(Unit) {
        loadUnicom()
        loadOverlay(syncForm = true)
        refreshBridge()
    }
    LaunchedEffect(carrier) {
        if (carrier == "telecom" && telecom == null) loadTelecom()
        // 悬浮窗跟随当前选中的运营商：选联通显示联通，选电信显示电信
        runCatching {
            val r = Api.request("PUT", "/api/unicom/overlay", JSONObject().put("carrier", carrier))
            overlay = r
            overlayPreview = r.optString("text", "")
        }
    }
    LaunchedEffect(overlayOpen) {
        if (overlayOpen) {
            refreshBridge()
            // 展开时刷新运行状态 / 预览；表单已同步过则不覆盖正在编辑的内容，
            // 首次 GET 失败（overlay 为空）时重试并同步表单。
            loadOverlay(syncForm = overlay == null)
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
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(CardColor)
                    .clickable { onBack() },
                contentAlignment = Alignment.Center,
            ) {
                Text("‹", fontSize = 26.sp, color = TextMain)
            }
            Spacer(Modifier.width(12.dp))
            Text(
                "流量监控",
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = TextMain,
                maxLines = 1,
            )
        }

        // 联通 / 电信分段选择
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(50))
                .background(CardColor)
                .border(1.dp, GlassBorder, RoundedCornerShape(50))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            listOf("unicom" to "联通", "telecom" to "电信").forEach { (key, label) ->
                val selected = carrier == key
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(50))
                        .background(if (selected) Teal else Color.Transparent)
                        .clickable {
                            carrier = key
                            prefs.edit().putString("mihomo-carrier", key).apply()
                            scope.launch {
                                runCatching {
                                    Api.request("PUT", "/api/unicom/overlay", JSONObject().put("carrier", key))
                                }
                            }
                        }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (selected) Color.White else TextSub,
                        maxLines = 1,
                    )
                }
            }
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
    // 悬浮按键（旧版同款蓝色圆形齿轮）：点按打开悬浮窗设置弹窗
    Box(
        Modifier
            .align(Alignment.BottomEnd)
            .padding(end = 18.dp, bottom = 22.dp)
            .size(54.dp)
            .clip(CircleShape)
            .background(Color(0xFF3D6E9E))
            .clickable { overlayOpen = true },
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.Settings, contentDescription = "流量悬浮窗", tint = Color.White, modifier = Modifier.size(28.dp))
    }
    }
    // 流量悬浮窗设置弹窗（旧版同款）：⚙ 悬浮按键点开，关闭不影响已启动的悬浮窗
    if (overlayOpen) {
        val ovEnabled = overlay?.optBoolean("enabled") == true
        val ovShow = ovEnabled || overlayRunning
        Dialog(onDismissRequest = { overlayOpen = false }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 640.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(CardColor)
                    .border(1.dp, GlassBorder, RoundedCornerShape(20.dp))
                    .padding(18.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "流量悬浮窗",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextMain,
                        modifier = Modifier.weight(1f),
                    )
                    Pill(if (ovShow) "运行中" else "未启动", ovShow)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "✕",
                        color = TextSub,
                        fontSize = 18.sp,
                        modifier = Modifier.clickable { overlayOpen = false },
                    )
                }
                Spacer(Modifier.height(6.dp))
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(0.dp),
                ) {
            Spacer(Modifier.height(12.dp))
            if (!overlayPerm) {
                ErrorBox(
                    "悬浮窗权限未授予，点击「启动」后将引导你到系统设置开启" +
                        "「显示在其他应用上层」。"
                )
                Spacer(Modifier.height(12.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TrafficField(
                    label = "字体大小（sp）",
                    value = ovFont,
                    onValueChange = { ovFont = it },
                    placeholder = "8",
                    decimal = true,
                    modifier = Modifier.weight(1f),
                )
                TrafficField(
                    label = "统一边距（dp）",
                    value = ovPad,
                    onValueChange = { ovPad = it },
                    placeholder = "5",
                    decimal = true,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TrafficField(
                    label = "边角弧度（dp）",
                    value = ovRadius,
                    onValueChange = { ovRadius = it },
                    placeholder = "5",
                    decimal = true,
                    modifier = Modifier.weight(1f),
                )
                TrafficField(
                    label = "查询间隔（分钟）",
                    value = ovInterval,
                    onValueChange = { ovInterval = it },
                    placeholder = "5",
                    numeric = true,
                    maxLength = 4,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ColorField(
                    label = "背景颜色",
                    value = ovBg,
                    onValueChange = { ovBg = it },
                    modifier = Modifier.weight(1f),
                )
                ColorField(
                    label = "字体颜色",
                    value = ovFg,
                    onValueChange = { ovFg = it },
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(12.dp))
            TrafficField(
                label = "自定义显示内容（可编辑）",
                value = ovTemplate,
                onValueChange = { ovTemplate = it },
                placeholder = "卡名\\n时: t2\\n剩: g1\\n耗: c\\n免: f",
                minLines = 3,
            )
            Spacer(Modifier.height(8.dp))
            Note(
                "自己改，保存后悬浮窗就按这个显示，不会自动加行。联通电信同一套占位符，" +
                    "选联通显示联通、选电信显示电信：卡名 运营商 t1 日期 t2 时间 " +
                    "g1 通用剩余 g2 通用总量 c 通用已用 f 定向已用 f2 定向总量 m 余额 p 套餐名；" +
                    "\\n 换行。"
            )
            Spacer(Modifier.height(12.dp))
            Text("悬浮窗预览", fontSize = 13.sp, color = TextSub)
            Spacer(Modifier.height(6.dp))
            if (overlayPreview.isNotBlank()) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(parseHexColor(ovBg) ?: Color(0xFF0B1B3A))
                        .padding(12.dp)
                ) {
                    Text(
                        overlayPreview.replace("\\n", "\n"),
                        color = parseHexColor(ovFg) ?: Color(0xFF35D07F),
                        fontSize = (ovFont.toFloatOrNull() ?: 8f)
                            .coerceIn(10f, 24f).sp,
                    )
                }
            } else {
                Note("暂无预览，点「立即查询」刷新。")
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostAction(
                    text = if (busy == "ovSave") "保存中…" else "保存",
                    enabled = busy == null,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        launchBusy("ovSave") {
                            try {
                                saveOverlay()
                                toast("悬浮窗设置已保存")
                            } catch (e: Exception) {
                                toast(friendlyError(e), long = true)
                            }
                        }
                    },
                )
                PrimaryAction(
                    text = when {
                        busy == "ovToggle" && ovShow -> "停止中…"
                        busy == "ovToggle" -> "启动中…"
                        ovShow -> "停止"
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
                                        // 照旧版：停止失败忽略，继续同步后端开关
                                    }
                                    try {
                                        overlay = Api.request(
                                            "POST", "/api/unicom/overlay/toggle",
                                            JSONObject().put("enabled", false),
                                        )
                                    } catch (e: Exception) {
                                        // 照旧版：开关同步失败忽略
                                    }
                                    loadOverlay(syncForm = false)
                                    refreshBridge()
                                    toast("悬浮窗已停止")
                                } else {
                                    saveOverlay()
                                    if (!bridge.hasPermission()) {
                                        bridge.openPermission()
                                        refreshBridge()
                                        toast(
                                            "请先在系统设置中开启「显示在其他应用上层」，" +
                                                "再回来点启动",
                                            long = true,
                                        )
                                        return@launchBusy
                                    }
                                    try {
                                        overlay = Api.request(
                                            "POST", "/api/unicom/overlay/toggle",
                                            JSONObject().put("enabled", true),
                                        )
                                    } catch (e: Exception) {
                                        // 照旧版：开关同步失败忽略
                                    }
                                    val ok = try {
                                        bridge.start()
                                    } catch (e: Exception) {
                                        false
                                    }
                                    loadOverlay(syncForm = false)
                                    refreshBridge()
                                    toast(
                                        if (ok) {
                                            "悬浮窗已启动，拖动可移动位置"
                                        } else {
                                            "悬浮窗服务启动失败，请检查悬浮窗权限"
                                        },
                                        long = !ok,
                                    )
                                }
                            } catch (e: Exception) {
                                toast(friendlyError(e), long = true)
                            }
                        }
                    },
                )
                GhostAction(
                    text = if (busy == "ovQuery") "查询中…" else "立即查询",
                    enabled = busy == null,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        launchBusy("ovQuery") {
                            try {
                                // 与悬浮窗服务同款请求：force 立即向运营商查询并返回渲染文本
                                val r = Api.request(
                                    "POST", "/api/unicom/overlay/query",
                                    JSONObject().put("force", true),
                                    60_000,
                                )
                                overlay = r
                                overlayPreview = r.optString("text", "")
                                refreshBridge()
                                toast("悬浮窗内容已刷新")
                                // 查询已刷新后端数据，静默同步页面展示
                                try {
                                    unicom = Api.request("GET", "/api/unicom")
                                } catch (e: Exception) {
                                    // 保持上次数据
                                }
                                if (telecom != null) {
                                    try {
                                        telecom = Api.request("GET", "/api/telecom")
                                    } catch (e: Exception) {
                                        // 保持上次数据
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
                "启动后可在任何界面显示一个可拖动的悬浮窗，实时显示套餐流量；" +
                    "点击悬浮窗回到 Mihomo Proxy。查询仍走本机 Go 后端，不会额外上传凭据。"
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

/** 颜色字段：旧版为系统取色器，原生版用十六进制文本 + 色块预览（字段值不变）。 */
@Composable
private fun ColorField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier, verticalAlignment = Alignment.Bottom) {
        Box(
            Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(parseHexColor(value) ?: Color(0xFFB0B7C3))
        )
        Spacer(Modifier.width(8.dp))
        TrafficField(
            label = label,
            value = value,
            onValueChange = onValueChange,
            placeholder = "#RRGGBB",
            maxLength = 9,
            modifier = Modifier.weight(1f),
        )
    }
}

// ---------------------------------------------------------------- 运营商汇总区

@Composable
private fun CarrierSummary(
    title: String,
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

/** 与旧版 ucFmt 一致：接口流量单位为 MB，换算字节后按 fmtBytes 展示。 */
private fun ucFmt(mb: Double): String =
    fmtBytes((max(0.0, mb) * 1048576.0).roundToLong().toDouble())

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

/** 悬浮窗数值字段转输入框文本：整数不带小数点（与旧版 JS 数字展示一致）。 */
private fun numText(d: JSONObject, name: String, fallback: String): String {
    if (!d.has(name) || d.isNull(name)) return fallback
    val v = d.optDouble(name, Double.NaN)
    if (v.isNaN()) return fallback
    return if (v == v.toLong().toDouble()) v.toLong().toString() else v.toString()
}

private fun parseHexColor(s: String): Color? = try {
    Color(android.graphics.Color.parseColor(s.trim()))
} catch (e: Exception) {
    null
}
