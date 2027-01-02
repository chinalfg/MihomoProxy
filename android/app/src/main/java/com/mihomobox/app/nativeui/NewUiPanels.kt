package com.mihomobox.app.nativeui

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * 新 UI 面板层：首页磁贴 / 底部图标全部在本层展开完成，
 * 不再跳转旧子页（traffic/files/host/logs/conns/profiles/settings）。
 * 面板覆盖在新首页之上，关闭回首页原位；内容为新样式重写，
 * 数据仍走原后端接口。
 */

private data class PanelMeta(val title: String, val sub: String)

private fun panelMeta(panel: String): PanelMeta = when (panel) {
    "traffic" -> PanelMeta("流量监控", "联通 / 电信用量")
    "host" -> PanelMeta("覆写混淆", "自定义 Host 与 SNI 同步")
    "files" -> PanelMeta("文件管理", "内置配置")
    "logs" -> PanelMeta("日志", "内核运行日志")
    "conns" -> PanelMeta("连接", "")
    "profiles", "profiles-form" -> PanelMeta("编辑配置", "配置列表 · 表单 · YAML")
    "profiles-add" -> PanelMeta("导入订阅", "文件 · 链接 · 剪贴板 · 空白配置")
    "proxies" -> PanelMeta("代理", "策略组与节点")
    "live" -> PanelMeta("实时流量", "速率 / 出口 / 延迟")
    "settings" -> PanelMeta("设置", "网络与常规")
    "cores" -> PanelMeta("内核管理", "切换 / 删除内核")
    else -> PanelMeta(panel, "")
}

@Composable
fun NewPanelHost(panel: String?, state: AppState, onClose: () -> Unit, onOpenPanel: (String) -> Unit) {
    // 底部上滑弹出：panel 非空时从底部滑入，关闭时下滑退出；
    // 关闭后保留 displayed 让退出动画播完，不瞬间消失。
    var displayed by remember { mutableStateOf(panel) }
    var visible by remember { mutableStateOf(false) }
    // 下滑关闭：拖动时面板跟手下移，松手超过阈值关闭，不够弹回。
    val dragOffset = remember { Animatable(0f) }
    val dragScope = rememberCoroutineScope()
    LaunchedEffect(panel) {
        if (panel != null) {
            dragOffset.snapTo(0f)
            displayed = panel
            visible = true
        } else {
            visible = false
        }
    }
    val current = displayed ?: return
    val meta = panelMeta(current)
    BackHandler(enabled = visible) { onClose() }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(220)),
        exit = fadeOut(tween(200)),
    ) {
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.38f))
                .clickable { onClose() }
        )
        AnimatedVisibility(
            visible = visible,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(tween(300)) { it },
            exit = slideOutVertically(tween(240)) { it },
        ) {
        val wrapContent = current in setOf("traffic", "host", "files")
        // 整个面板可下滑关闭：内容区可滚动时滚动优先，
        // 把手/标题/空白处下滑跟手，松手过阈值关闭、否则弹回。
        val dragDown = Modifier.pointerInput(current) {
            val threshold = 72.dp.toPx()
            detectVerticalDragGestures(
                onDragEnd = {
                    if (dragOffset.value > threshold) onClose()
                    else dragScope.launch { dragOffset.animateTo(0f, tween(180)) }
                },
                onDragCancel = {
                    dragScope.launch { dragOffset.animateTo(0f, tween(180)) }
                },
            ) { change, dragAmount ->
                change.consume()
                dragScope.launch {
                    dragOffset.snapTo((dragOffset.value + dragAmount).coerceAtLeast(0f))
                }
            }
        }
        Column(
            (if (wrapContent) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().fillMaxHeight(0.93f))
                .offset { IntOffset(0, dragOffset.value.roundToInt()) }
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .background(LiveTheme.palette.bg)
                .clickable(enabled = false) {}
                .then(dragDown)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Box(
                Modifier.align(Alignment.CenterHorizontally).width(44.dp).height(5.dp)
                    .clip(RoundedCornerShape(50)).background(BorderColor)
            )
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(meta.title, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TextMain)
                    if (meta.sub.isNotBlank()) Text(meta.sub, fontSize = 12.5.sp, color = TextSub)
                }
                Box(
                    Modifier.size(38.dp).clip(CircleShape).background(CardColor)
                        .border(1.dp, BorderColor, CircleShape).clickable { onClose() },
                    contentAlignment = Alignment.Center,
                ) { Text("×", fontSize = 20.sp, color = TextMain) }
            }
            Spacer(Modifier.height(12.dp))
            Box(if (wrapContent) Modifier else Modifier.weight(1f)) {
                when (current) {
                    "traffic" -> NewTrafficContent()
                    "host" -> NewHostContent(state)
                    "files" -> NewFilesContent()
                    "logs" -> NewLogsContent()
                    "conns" -> NewConnsContent()
                    "profiles" -> NewProfilesContent(initialAdd = false)
                    "profiles-add" -> NewProfilesContent(initialAdd = true)
                    "profiles-form" -> NewProfilesContent(initialAdd = false, autoForm = true)
                    "proxies" -> NewProxiesContent(state)
                    "live" -> NewLiveContent(state)
                    "settings" -> NewSettingsContent(state, onOpenPanel)
                    "cores" -> NewCoresContent()
                    else -> Text("未知面板", color = TextSub)
                }
            }
        }
        }
    }
    }
}

/** 新 UI tab 页外壳：大标题 + 内容，与首页同视觉。 */
@Composable
fun NewTabShell(title: String, sub: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(title, fontSize = 30.sp, fontWeight = FontWeight.Bold, color = TextMain)
        Text(sub, fontSize = 12.5.sp, color = TextSub)
        Spacer(Modifier.height(12.dp))
        Box(Modifier.weight(1f)) { content() }
    }
}

@Composable
private fun PanelCard(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(CardColor)
            .border(1.dp, GlassBorder, RoundedCornerShape(20.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

@Composable
private fun LoadingRow(text: String = "正在读取…") {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(color = Teal, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, color = TextSub, fontSize = 14.sp)
    }
}

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(50))
            .background(if (selected) Teal else CardColor)
            .border(1.dp, if (selected) Teal else BorderColor, RoundedCornerShape(50))
            .clickable { onClick() }.padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Text(
            text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            color = if (selected) Color.White else TextSub,
        )
    }
}

@Composable
private fun PrimaryBtn(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick, enabled = enabled,
        colors = ButtonDefaults.buttonColors(containerColor = Teal),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().height(46.dp),
    ) { Text(text, fontWeight = FontWeight.SemiBold) }
}

private fun fmtMb(v: Double): String = when {
    v >= 1024 -> String.format(java.util.Locale.US, "%.2f GB", v / 1024)
    v > 0 -> String.format(java.util.Locale.US, "%.0f MB", v)
    else -> "0 MB"
}

// ---------------------------------------------------------------- 流量监控

@Composable
fun NewTrafficContent() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var carrier by remember { mutableStateOf("unicom") }
    var data by remember { mutableStateOf<JSONObject?>(null) }
    var busy by remember { mutableStateOf(false) }
    var phone by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    // 联通官方图形验证：后端 need_verification 时弹官方页，验证后带
    // verification_id + result_token 自动重发原请求，最多 2 轮。
    var ucVerify by remember { mutableStateOf<JSONObject?>(null) }
    var ucVerifyAction by remember { mutableStateOf("password") }
    var ucVerifyMobile by remember { mutableStateOf("") }
    var ucVerifyRounds by remember { mutableStateOf(0) }

    suspend fun load() {
        data = try {
            Api.request("GET", if (carrier == "unicom") "/api/unicom" else "/api/telecom")
        } catch (e: Exception) {
            JSONObject().put("configured", false).put("error", friendlyError(e))
        }
    }
    LaunchedEffect(carrier) { data = null; load() }

    fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try { block() } catch (e: Exception) { showErrorToast(context, e) }
            finally { busy = false }
        }
    }

    suspend fun doUnicom(action: String, secret: String?, verifyId: String?, resultToken: String?, rounds: Int) {
        val mobile = phone.trim()
        val body = JSONObject().put("mobile", mobile)
        if (verifyId != null) {
            body.put("verification_id", verifyId).put("result_token", resultToken ?: "")
        } else if (action == "sms") body.put("code", secret ?: "")
        else if (action == "password") body.put("password", secret ?: "")
        val path = when (action) {
            "send" -> "/api/unicom/login/sms/send"
            "sms" -> "/api/unicom/login/sms"
            else -> "/api/unicom/login/password"
        }
        val res = Api.request("POST", path, body, 60_000)
        if (res.optBoolean("need_verification")) {
            if (rounds >= 2) {
                Toast.makeText(context, "联通仍要求身份验证，请先在「中国联通」App 完成验证再试", Toast.LENGTH_LONG).show()
                return
            }
            ucVerifyAction = action; ucVerifyMobile = mobile; ucVerifyRounds = rounds + 1
            ucVerify = res.optJSONObject("verification")
            Toast.makeText(context, "请完成联通官方图形验证", Toast.LENGTH_LONG).show()
            return
        }
        if (action == "send") {
            Toast.makeText(context, res.optString("message", "验证码已发送"), Toast.LENGTH_LONG).show()
        } else {
            password = ""; code = ""; data = res
            Toast.makeText(context, "登录成功", Toast.LENGTH_SHORT).show()
            load()
        }
    }

    Column(
        Modifier.fillMaxWidth().heightIn(max = 720.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("联通", carrier == "unicom") { carrier = "unicom" }
            Chip("电信", carrier == "telecom") { carrier = "telecom" }
            Spacer(Modifier.weight(1f))
            Chip(if (busy) "查询中…" else "查询", false) {
                run {
                    data = Api.request(
                        "POST",
                        if (carrier == "unicom") "/api/unicom/query" else "/api/telecom/query",
                        JSONObject(), 60_000,
                    )
                    Toast.makeText(context, "查询完成", Toast.LENGTH_SHORT).show()
                }
            }
        }
        val d = data
        PanelCard {
            if (d == null) LoadingRow() else {
                val cur = d.optJSONObject("current")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (d.optBoolean("configured")) "已登录" else "未登录",
                            fontSize = 17.sp, fontWeight = FontWeight.Bold, color = TextMain,
                        )
                        val pkg = d.optString("package", "")
                        val ph = d.optString("phone", "")
                        Text(
                            listOf(pkg, ph).filter { it.isNotBlank() }.joinToString(" · ")
                                .ifBlank { "登录后显示套餐用量" },
                            fontSize = 12.5.sp, color = TextSub,
                        )
                    }
                    if (cur != null && cur.optDouble("general_total", 0.0) > 0) {
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                fmtMb(cur.optDouble("general_total", 0.0) - cur.optDouble("general_used", 0.0)),
                                fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TealDark,
                            )
                            Text("通用剩余", fontSize = 11.sp, color = TextSub)
                        }
                    }
                }
                if (cur != null) {
                    Text(
                        "通用 已用 ${fmtMb(cur.optDouble("general_used", 0.0))} / 总量 ${fmtMb(cur.optDouble("general_total", 0.0))}",
                        fontSize = 13.sp, color = TextMain,
                    )
                    if (cur.optDouble("free_total", 0.0) > 0 || cur.optBoolean("free_unlimited")) {
                        Text(
                            if (cur.optBoolean("free_unlimited")) "定向免流 不限量"
                            else "定向 已用 ${fmtMb(cur.optDouble("free_used", 0.0))} / 总量 ${fmtMb(cur.optDouble("free_total", 0.0))}",
                            fontSize = 13.sp, color = TextMain,
                        )
                    }
                }
                val err = d.optString("error", "")
                if (err.isNotBlank()) Text(err, fontSize = 12.5.sp, color = Color(0xFFE5484D))
            }
        }
        PanelCard {
            Text("登录", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextMain)
            OutlinedTextField(
                value = phone, onValueChange = { phone = it.filter { c -> c.isDigit() }.take(11) },
                label = { Text("手机号") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = password, onValueChange = { password = it },
                label = { Text("服务密码") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                modifier = Modifier.fillMaxWidth(),
            )
            PrimaryBtn(if (busy) "处理中…" else "服务密码登录", enabled = !busy) {
                run {
                    if (carrier == "unicom") {
                        doUnicom("password", password, null, null, 0)
                    } else {
                        val res = Api.request(
                            "PUT", "/api/telecom",
                            JSONObject().put("phone", phone.trim()).put("password", password.trim()),
                        )
                        password = ""; data = res
                        Toast.makeText(context, "登录成功", Toast.LENGTH_SHORT).show()
                        load()
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = code, onValueChange = { code = it.filter { c -> c.isDigit() }.take(6) },
                    label = { Text("短信验证码") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(enabled = !busy, onClick = {
                    run {
                        if (carrier == "unicom") doUnicom("send", null, null, null, 0)
                        else {
                            Api.request("POST", "/api/telecom/sms/send",
                                JSONObject().put("phone", phone.trim()), 60_000)
                            Toast.makeText(context, "验证码已发送", Toast.LENGTH_SHORT).show()
                        }
                    }
                }) { Text("发验证码") }
            }
            OutlinedButton(
                enabled = !busy, modifier = Modifier.fillMaxWidth().height(44.dp),
                onClick = {
                    run {
                        if (carrier == "unicom") doUnicom("sms", code.trim(), null, null, 0)
                        else {
                            val res = Api.request("POST", "/api/telecom/sms/login",
                                JSONObject().put("phone", phone.trim()).put("code", code.trim()), 60_000)
                            code = ""; data = res
                            Toast.makeText(context, "登录成功", Toast.LENGTH_SHORT).show()
                            load()
                        }
                    }
                },
            ) { Text("短信登录") }
            Text(
                "凭据只提交本机后端直连运营商官方接口，不保存密码输入。联通要求图形验证时会弹出官方验证页，完成后自动继续。",
                fontSize = 11.5.sp, color = TextSub,
            )
        }
        Spacer(Modifier.height(8.dp))
    }
    ucVerify?.let { verify ->
        UnicomVerifyDialog(
            verification = verify,
            onCancel = {
                ucVerify = null
                Toast.makeText(context, "已取消联通身份验证", Toast.LENGTH_SHORT).show()
            },
            onResult = { resultToken ->
                val verifyId = verify.optString("id")
                val action = ucVerifyAction
                val rounds = ucVerifyRounds
                phone = ucVerifyMobile
                ucVerify = null
                run { doUnicom(action, null, verifyId, resultToken, rounds) }
            },
        )
    }
}

// ---------------------------------------------------------------- 覆写混淆

@Composable
fun NewHostContent(state: AppState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var loaded by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var savedHost by remember { mutableStateOf("") }
    var savedEnabled by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    var sync by remember { mutableStateOf(true) }

    fun apply(d: JSONObject) {
        savedHost = d.optString("host", "")
        savedEnabled = d.optBoolean("enabled", false)
        input = savedHost
        sync = d.optBoolean("sync_sni", true)
        loaded = true
    }
    LaunchedEffect(Unit) {
        try { apply(Api.request("GET", "/api/host-override")) }
        catch (e: Exception) { loaded = true; showErrorToast(context, e) }
    }
    fun submit(payload: JSONObject, msg: String) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val res = Api.request("PUT", "/api/host-override", payload, 60_000)
                if (res.has("host")) apply(res)
                else apply(Api.request("GET", "/api/host-override"))
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            } catch (e: Exception) { showErrorToast(context, e) }
            finally { busy = false }
        }
    }

    Column(
        Modifier.fillMaxWidth().heightIn(max = 720.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PanelCard {
            if (!loaded) LoadingRow() else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (savedEnabled && savedHost.isNotBlank()) "已启用" else "普通模式",
                            fontSize = 17.sp, fontWeight = FontWeight.Bold, color = TextMain,
                        )
                        Text(
                            savedHost.ifBlank { "未设置" }, fontSize = 13.sp, color = TextSub,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (savedHost.isNotBlank()) {
                        Switch(
                            checked = savedEnabled && savedHost.isNotBlank(), enabled = !busy,
                            onCheckedChange = { checked ->
                                submit(
                                    JSONObject().put("host", savedHost)
                                        .put("enabled", checked).put("sync_sni", sync),
                                    if (checked) "已启用并重启内核" else "已取消 Host 并重启内核",
                                )
                            },
                        )
                    }
                }
                Text(
                    "内核 ${if (state.running) "运行中" else "已停止"} · 保存后写入订阅原文并重启",
                    fontSize = 12.sp, color = TextSub,
                )
            }
        }
        PanelCard {
            OutlinedTextField(
                value = input, onValueChange = { input = it.trim() },
                label = { Text("自定义 Host") }, singleLine = true,
                placeholder = { Text("例如 example.com") },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("同步 TLS SNI", fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = TextMain)
                    Text("同时改写 SNI / authority", fontSize = 12.sp, color = TextSub)
                }
                Switch(checked = sync, onCheckedChange = { sync = it })
            }
            PrimaryBtn(if (busy) "保存中…" else "保存并启用", enabled = !busy && input.isNotBlank()) {
                submit(
                    JSONObject().put("host", input).put("enabled", true).put("sync_sni", sync),
                    "已保存并重启内核",
                )
            }
            if (savedHost.isNotBlank()) {
                OutlinedButton(
                    enabled = !busy, modifier = Modifier.fillMaxWidth().height(44.dp),
                    onClick = {
                        submit(
                            JSONObject().put("host", "").put("enabled", false).put("sync_sni", sync),
                            "已取消 Host，恢复订阅原文",
                        )
                    },
                ) { Text("取消 Host", color = Color(0xFFE5484D)) }
            }
        }
    }
}

// ---------------------------------------------------------------- 文件管理
// 原版内容整表恢复：内置配置 conflg.yaml / 免流配置.yaml 两份整文件，
// 不拆数据目录文件夹。点卡预览整文件，导入为订阅配置，分享整文件。

@Composable
fun NewFilesContent() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sizes by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var loadError by remember { mutableStateOf("") }
    var importing by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<Pair<BuiltinConfig, String>?>(null) }

    suspend fun readConfig(c: BuiltinConfig): String = withContext(Dispatchers.IO) {
        context.assets.open("configs/" + c.asset).use { it.readBytes().toString(Charsets.UTF_8) }
    }

    LaunchedEffect(Unit) {
        val got = mutableMapOf<String, Int>()
        for (c in builtinConfigs) {
            try {
                got[c.asset] = withContext(Dispatchers.IO) {
                    context.assets.open("configs/" + c.asset).use { it.available() }
                }
            } catch (e: Exception) {
                loadError = "读取 ${c.display} 失败：${e.message ?: e.javaClass.simpleName}"
            }
        }
        sizes = got
    }

    preview?.let { (c, text) ->
        AlertDialog(
            onDismissRequest = { preview = null },
            title = { Text(c.display) },
            text = {
                Box(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
                    Text(
                        text.ifBlank { "（空文件）" }, fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace, color = TextMain,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { preview = null }) { Text("关闭", color = TealDark) }
            },
        )
    }

    Column(
        Modifier.fillMaxWidth().heightIn(max = 720.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("内置配置", fontSize = 13.sp, color = TextSub)
        PanelCard {
            builtinConfigs.forEachIndexed { idx, c ->
                if (idx > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(BorderColor))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .clickable {
                            if (preview == null) scope.launch {
                                try { preview = c to readConfig(c) }
                                catch (e: Exception) { showErrorToast(context, e) }
                            }
                        }.padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            c.display, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold,
                            color = TextMain, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "YAML 配置 · " + fmtBytes((sizes[c.asset] ?: 0).toDouble()),
                            fontSize = 11.5.sp, color = TextSub,
                        )
                    }
                    TextButton(
                        enabled = importing == null,
                        onClick = {
                            importing = c.asset
                            AppScope.launch {
                                try {
                                    val text = readConfig(c)
                                    val display = c.display.substringBeforeLast('.').trim()
                                        .ifBlank { "内置配置" }
                                    Api.request(
                                        "POST", "/api/profiles/import",
                                        JSONObject().put("name", display).put("content", text),
                                        60_000,
                                    )
                                    Toast.makeText(
                                        context, "已导入「$display」，可在订阅页查看",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                } catch (e: Exception) { showErrorToast(context, e) }
                                finally { importing = null }
                            }
                        },
                    ) {
                        if (importing == c.asset) {
                            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                        }
                        Text("导入", color = TealDark)
                    }
                    TextButton(onClick = {
                        scope.launch {
                            try {
                                val text = readConfig(c)
                                val send = Intent().apply {
                                    action = Intent.ACTION_SEND
                                    putExtra(Intent.EXTRA_TEXT, text)
                                    putExtra(Intent.EXTRA_SUBJECT, c.display)
                                    type = "text/plain"
                                }
                                context.startActivity(Intent.createChooser(send, "分享 ${c.display}"))
                            } catch (e: Exception) { showErrorToast(context, e) }
                        }
                    }) { Text("分享", color = TextSub) }
                }
            }
        }
        if (loadError.isNotEmpty()) {
            Text(loadError, fontSize = 11.5.sp, color = Color(0xFFE5484D))
        }
        Text("点文件预览整文件，导入为订阅配置。", fontSize = 11.5.sp, color = TextSub)
        Spacer(Modifier.height(8.dp))
    }
}

// ---------------------------------------------------------------- 日志

@Composable
fun NewLogsContent() {
    val scope = rememberCoroutineScope()
    var logs by remember { mutableStateOf<List<String>>(emptyList()) }
    var lastId by remember { mutableStateOf(0L) }
    var loaded by remember { mutableStateOf(false) }
    var paused by remember { mutableStateOf(false) }
    var level by remember { mutableStateOf("all") }
    var error by remember { mutableStateOf<String?>(null) }

    suspend fun load(append: Boolean) {
        try {
            val data = Api.request("GET", "/api/logs?after=" + if (append) lastId else 0L)
            val arr = data.optJSONArray("logs")
            val lines = mutableListOf<String>()
            var maxId = lastId
            if (arr != null) for (i in 0 until arr.length()) {
                val l = arr.optJSONObject(i) ?: continue
                val id = l.optLong("id", 0L)
                if (id > maxId) maxId = id
                val lv = l.optString("level", "info").lowercase()
                if (level == "all" || lv == level || (level == "warning" && lv == "warn")) {
                    lines.add("${l.optString("time", "")} [$lv] ${l.optString("msg", "")}")
                }
            }
            logs = if (append) (logs + lines).takeLast(500) else lines.takeLast(500)
            lastId = maxId; loaded = true; error = null
        } catch (e: Exception) {
            loaded = true; error = friendlyError(e)
        }
    }
    LaunchedEffect(level) { logs = emptyList(); lastId = 0L; load(false) }
    // 前台守卫：开着面板切后台停轮询，回前台续（内核转发不受影响）
    val foreground = rememberAppForeground()
    LaunchedEffect(paused, foreground) {
        if (paused || !foreground) return@LaunchedEffect
        while (true) {
            delay(4000)
            load(true)
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("all" to "全部", "info" to "信息", "warning" to "警告", "error" to "错误")
                .forEach { (v, label) -> Chip(label, level == v) { level = v } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip(if (paused) "继续" else "暂停", paused) { paused = !paused }
            Chip("刷新", false) { scope.launch { load(true) } }
            Chip("清空", false) { logs = emptyList() }
        }
        PanelCard {
            when {
                !loaded -> LoadingRow()
                error != null && logs.isEmpty() ->
                    Text(error!!, color = Color(0xFFE5484D), fontSize = 13.5.sp)
                logs.isEmpty() -> Text("暂无日志", color = TextSub)
                else -> logs.takeLast(300).forEach { line ->
                    Text(
                        line, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace,
                        color = if (line.contains("[error]")) Color(0xFFE5484D) else TextMain,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

// ---------------------------------------------------------------- 活跃连接

@Composable
fun NewConnsContent() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var conns by remember { mutableStateOf<List<JSONObject>?>(null) }
    var total by remember { mutableStateOf(0) }
    var upTotal by remember { mutableStateOf(0.0) }
    var downTotal by remember { mutableStateOf(0.0) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showSearch by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }

    suspend fun load() {
        try {
            val data = Api.request("GET", "/api/connections", timeoutMs = 8_000)
            total = data.optInt("total", 0)
            upTotal = data.optDouble("uploadTotal", 0.0)
            downTotal = data.optDouble("downloadTotal", 0.0)
            val arr = data.optJSONArray("connections")
            val list = mutableListOf<JSONObject>()
            if (arr != null) for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { list.add(it) }
            }
            conns = list.sortedByDescending { it.optDouble("download", 0.0) }
            if (total < conns!!.size) total = conns!!.size
            error = null
        } catch (e: Exception) {
            error = friendlyError(e)
            if (conns == null) conns = emptyList()
        }
    }
    // 前台守卫：开着面板切后台停轮询，回前台立即拉一次续上
    val foreground = rememberAppForeground()
    LaunchedEffect(foreground) {
        if (!foreground) return@LaunchedEffect
        while (true) {
            load()
            delay(5000)
        }
    }
    fun closeAll() {
        if (busy || conns.isNullOrEmpty()) return
        busy = true
        scope.launch {
            try {
                Api.request("DELETE", "/api/mihomo/connections")
                Toast.makeText(context, "已关闭全部连接", Toast.LENGTH_SHORT).show()
                load()
            } catch (e: Exception) { showErrorToast(context, e) }
            finally { busy = false }
        }
    }

    val q = query.trim().lowercase()
    val shown = (conns ?: emptyList()).filter { c ->
        if (q.isEmpty()) true else {
            val meta = c.optJSONObject("metadata") ?: JSONObject()
            listOf(
                meta.optString("host", ""), meta.optString("destinationIP", ""),
                meta.optString("process", ""), c.optString("rule", ""),
                c.optString("rulePayload", ""),
            ).any { it.lowercase().contains(q) }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 顶部：搜索 / 全部关闭（纯文字，无图标）
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End,
        ) {
            Text(
                "搜索", fontSize = 15.sp, color = TextMain,
                modifier = Modifier.clickable {
                    showSearch = !showSearch
                    if (!showSearch) query = ""
                }.padding(horizontal = 10.dp, vertical = 6.dp),
            )
            Text(
                "全部关闭", fontSize = 15.sp, color = TextMain,
                modifier = Modifier.clickable { closeAll() }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
        if (showSearch) {
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                placeholder = { Text("搜索域名 / 进程 / 规则") },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
            )
        }
        // 汇总卡：活跃连接 / 上行总量 / 下行总量
        PanelCard {
            Row(Modifier.fillMaxWidth()) {
                listOf(
                    "活跃连接" to "$total",
                    "上行总量" to fmtBytes(upTotal),
                    "下行总量" to fmtBytes(downTotal),
                ).forEachIndexed { i, (label, value) ->
                    Column(
                        Modifier.weight(1f),
                        horizontalAlignment = when (i) {
                            0 -> Alignment.Start
                            1 -> Alignment.CenterHorizontally
                            else -> Alignment.End
                        },
                    ) {
                        Text(label, fontSize = 13.sp, color = TextSub)
                        Text(
                            value, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                            color = TextMain, maxLines = 1,
                        )
                    }
                }
            }
        }
        Text("连接列表", fontSize = 14.sp, color = Color(0xFF7A8699))
        when {
            conns == null -> LoadingRow()
            error != null && shown.isEmpty() ->
                Text(error!!, color = Color(0xFFE5484D), fontSize = 13.5.sp)
            shown.isEmpty() -> Text(
                if (q.isEmpty()) "暂无活跃连接" else "没有匹配的连接", color = TextSub,
            )
            else -> shown.take(100).forEach { c ->
                val meta = c.optJSONObject("metadata") ?: JSONObject()
                val hostOnly = meta.optString("host", "")
                val ip = meta.optString("destinationIP", "")
                val port = meta.optString("destinationPort", "")
                val host = when {
                    hostOnly.isNotBlank() -> hostOnly
                    ip.isNotBlank() && port.isNotBlank() -> "$ip:$port"
                    ip.isNotBlank() -> ip
                    else -> "—"
                }
                val chains = c.optJSONArray("chains")
                val chain = if (chains == null) "" else
                    (0 until chains.length()).map { chains.optString(it) }
                        .filter { it.isNotBlank() }.reversed().joinToString(" → ")
                val rule = c.optString("rule", "")
                val payload = c.optString("rulePayload", "")
                val ruleText = when {
                    rule.isBlank() -> ""
                    payload.isBlank() -> rule
                    else -> "$rule($payload)"
                }
                val process = meta.optString("process", "")
                    .ifBlank { meta.optString("processPath", "") }
                PanelCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFFEEF0F2))
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                        ) {
                            Text(
                                meta.optString("network", "tcp").uppercase(),
                                fontSize = 11.sp, color = TextSub,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            host, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                            color = TextMain, maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "×", fontSize = 18.sp, color = TextSub,
                            modifier = Modifier.clip(CircleShape).clickable {
                                val id = c.optString("id", "")
                                if (id.isNotBlank() && !busy) {
                                    busy = true
                                    scope.launch {
                                        try {
                                            Api.request(
                                                "DELETE",
                                                "/api/mihomo/connections/" + Api.enc(id),
                                            )
                                            load()
                                        } catch (e: Exception) { showErrorToast(context, e) }
                                        finally { busy = false }
                                    }
                                }
                            }.padding(horizontal = 6.dp),
                        )
                    }
                    if (chain.isNotBlank()) Text(
                        chain, fontSize = 13.sp, color = Color(0xFF2F7DE1),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (ruleText.isNotBlank()) Text(
                        ruleText, fontSize = 12.5.sp, color = TextSub,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Box(Modifier.fillMaxWidth().height(1.dp).background(BorderColor))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "↑ ${fmtBytes(c.optDouble("upload", 0.0))}   " +
                                "↓ ${fmtBytes(c.optDouble("download", 0.0))}",
                            fontSize = 12.5.sp, color = TextSub,
                            modifier = Modifier.weight(1f),
                        )
                        if (process.isNotBlank()) Text(
                            process, fontSize = 12.5.sp, color = TextSub,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

// ---------------------------------------------------------------- 订阅

private data class NewProfile(val name: String, val active: Boolean, val updatedAt: String)

@Composable
fun NewProfilesContent(initialAdd: Boolean, autoForm: Boolean = false) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var profiles by remember { mutableStateOf<List<NewProfile>?>(null) }
    var busyName by remember { mutableStateOf<String?>(null) }
    var showImportLink by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf("") }
    var importing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<NewProfile?>(null) }
    var editing by remember { mutableStateOf<NewProfile?>(null) }
    // 原版十区配置表单（ProfileEditPage）入口：非空时整面板替换订阅列表
    var formProfile by remember { mutableStateOf<NewProfile?>(null) }
    var resourcesFor by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var yaml by remember { mutableStateOf("") }
    var yamlBusy by remember { mutableStateOf(false) }

    suspend fun load() {
        try {
            val data = Api.request("GET", "/api/profiles")
            val arr = data.optJSONArray("profiles")
            val list = mutableListOf<NewProfile>()
            if (arr != null) for (i in 0 until arr.length()) {
                val p = arr.optJSONObject(i) ?: continue
                list.add(
                    NewProfile(
                        p.optString("name"), p.optBoolean("active"),
                        p.optString("updated_at", ""),
                    )
                )
            }
            profiles = list
        } catch (e: Exception) {
            profiles = emptyList(); showErrorToast(context, e)
        }
    }
    LaunchedEffect(Unit) { load() }
    // 底部编辑键直达：列表加载后自动打开当前启用配置的十区表单（只开一次）
    var autoFormDone by remember { mutableStateOf(false) }
    LaunchedEffect(profiles) {
        if (autoForm && !autoFormDone && profiles != null) {
            autoFormDone = true
            profiles?.firstOrNull { it.active }?.let { formProfile = it }
        }
    }

    fun act(name: String, block: suspend () -> String) {
        if (busyName != null) return
        busyName = name
        scope.launch {
            try {
                val msg = block()
                if (msg.isNotBlank()) Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                load()
            } catch (e: Exception) { showErrorToast(context, e) }
            finally { busyName = null }
        }
    }


    // 原版加号内容：导入订阅四项（文件 / 链接 / 剪贴板 / 新建空白），
    // 与原版 ProfilesPage 的 + 完全一致，不再是名称+单链接表单。
    val configPicker = rememberConfigFilePicker { scope.launch { load() } }
    suspend fun importLines(lines: List<String>): Triple<Int, Int, String?> {
        var ok = 0; var fail = 0; var firstErr: String? = null
        val existing = (profiles ?: emptyList()).map { it.name }.toMutableList()
        for (line in lines) {
            try {
                val isHttp = line.startsWith("http://") || line.startsWith("https://")
                val payload = JSONObject()
                if (isHttp) {
                    val stem = line.substringBefore("?").substringAfterLast("/")
                        .substringBeforeLast(".").ifBlank { "订阅" }
                    var name = stem; var n = 2
                    while (name in existing) { name = "$stem ($n)"; n++ }
                    payload.put("name", name); payload.put("url", line); existing.add(name)
                } else payload.put("content", line)
                Api.request("POST", "/api/profiles/import", payload, 60_000); ok++
            } catch (e: Exception) { fail++; if (firstErr == null) firstErr = friendlyError(e) }
        }
        return Triple(ok, fail, firstErr)
    }
    fun importFromClipboard() {
        if (importing) return
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val text = cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)
            ?.coerceToText(context)?.toString()?.trim().orEmpty()
        if (text.isEmpty()) { Toast.makeText(context, "剪贴板为空", Toast.LENGTH_SHORT).show(); return }
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        importing = true
        scope.launch {
            try {
                if (lines.isNotEmpty() && lines.all { it.startsWith("http://") || it.startsWith("https://") }) {
                    val (ok, fail, firstErr) = importLines(lines)
                    Toast.makeText(context, "已从剪贴板导入 $ok 条订阅" +
                        (if (fail > 0) "，失败 $fail 条：$firstErr" else ""), Toast.LENGTH_LONG).show()
                } else {
                    Api.request("POST", "/api/profiles/import", JSONObject().put("content", text), 60_000)
                    Toast.makeText(context, "已从剪贴板导入", Toast.LENGTH_SHORT).show()
                }
                load()
            } catch (e: Exception) { showErrorToast(context, e) } finally { importing = false }
        }
    }
    fun newBlankConfig() {
        if (importing) return
        importing = true
        scope.launch {
            try {
                val existing = (profiles ?: emptyList()).map { it.name }
                var name = "空白配置"; var n = 2
                while (name in existing) { name = "空白配置 ($n)"; n++ }
                Api.request("POST", "/api/profiles/import", JSONObject().put("name", name).put(
                    "content", "mixed-port: 7890\nmode: rule\nproxies: []\nproxy-groups: []\nrules:\n  - MATCH,DIRECT\n"), 60_000)
                Toast.makeText(context, "已新建「$name」", Toast.LENGTH_SHORT).show(); load()
            } catch (e: Exception) { showErrorToast(context, e) } finally { importing = false }
        }
    }

    deleting?.let { p ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("删除订阅") },
            text = { Text("确定删除配置「${p.name}」吗？") },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    act(p.name) {
                        Api.request("DELETE", "/api/profiles/" + Api.enc(p.name))
                        "已删除"
                    }
                }) { Text("删除", color = Color(0xFFE5484D)) }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text("取消", color = TextSub) }
            },
        )
    }
    editing?.let { p ->
        AlertDialog(
            onDismissRequest = { if (!yamlBusy) editing = null },
            title = { Text("编辑 ${p.name}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                OutlinedTextField(
                    value = yaml, onValueChange = { yaml = it },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 260.dp, max = 460.dp),
                    textStyle = androidx.compose.ui.text.TextStyle(
                        fontFamily = FontFamily.Monospace, fontSize = 12.sp,
                    ),
                )
            },
            confirmButton = {
                TextButton(enabled = !yamlBusy, onClick = {
                    yamlBusy = true
                    scope.launch {
                        try {
                            val out = Api.request(
                                "PUT", "/api/profiles/" + Api.enc(p.name) + "/raw",
                                JSONObject().put("content", yaml), 60_000,
                            )
                            Toast.makeText(
                                context,
                                if (out.optBoolean("restarted")) "已保存并重启内核" else "已保存",
                                Toast.LENGTH_SHORT,
                            ).show()
                            editing = null; load()
                        } catch (e: Exception) { showErrorToast(context, e) }
                        finally { yamlBusy = false }
                    }
                }) { Text(if (yamlBusy) "保存中…" else "保存并应用", color = TealDark) }
            },
            dismissButton = {
                TextButton(enabled = !yamlBusy, onClick = { editing = null }) {
                    Text("取消", color = TextSub)
                }
            },
        )
    }

    resourcesFor?.let { (name, extend) ->
        ResourcesPage(profile = name, extend = extend, onBack = { resourcesFor = null })
        return
    }
    formProfile?.let { p ->
        ProfileEditPage(
            profile = Profile(p.name, p.active, "", p.updatedAt),
            onBack = { formProfile = null; scope.launch { load() } },
            onOpenYaml = { prof ->
                editing = NewProfile(prof.name, prof.active, prof.updatedAt)
                yaml = ""; yamlBusy = true
                scope.launch {
                    try {
                        val data = Api.request("GET", "/api/profiles/" + Api.enc(prof.name) + "/raw")
                        yaml = data.optString("content", "")
                    } catch (e: Exception) { showErrorToast(context, e); editing = null }
                    finally { yamlBusy = false }
                }
            },
            onOpenResources = { name, extend -> resourcesFor = name to extend },
        )
        return
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 加号面板只做导入（四项），配置列表卡统一在底部第一个铅笔里；
        // 铅笔面板不再放导入入口，只留全部更新/刷新 + 配置列表。
        if (!initialAdd) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("全部更新", false) {
                act("__all__") {
                    Api.request("POST", "/api/profiles/refresh-all", JSONObject(), 60_000)
                    "已全部更新"
                }
            }
            Chip("刷新", false) { scope.launch { load() } }
        }
        if (initialAdd) {
            PanelCard {
                Text("导入订阅", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextMain)
                @Composable
                fun choiceRow(label: String, act: () -> Unit) {
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = !importing) { act() }
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                    ) { Text(label, fontSize = 15.sp, color = TextMain) }
                }
                choiceRow("从文件导入") { configPicker() }
                choiceRow("从链接导入") { showImportLink = !showImportLink }
                if (showImportLink) {
                    Text("订阅链接（每行一条，可批量）", fontSize = 13.sp, color = TextSub)
                    OutlinedTextField(
                        value = importText, onValueChange = { importText = it },
                        placeholder = { Text("https://example.com/sub/1") },
                        modifier = Modifier.fillMaxWidth(), minLines = 3,
                    )
                    PrimaryBtn(if (importing) "导入中…" else "导入", enabled = !importing) {
                        val lines = importText.lines().map { it.trim() }
                            .filter { it.isNotEmpty() && !it.startsWith("#") }
                        if (lines.isEmpty()) {
                            Toast.makeText(context, "请输入至少一条订阅链接", Toast.LENGTH_SHORT).show()
                        } else {
                            importing = true
                            scope.launch {
                                val (ok, fail, firstErr) = importLines(lines)
                                importing = false
                                if (ok > 0) { showImportLink = false; importText = "" }
                                Toast.makeText(context, "已导入 $ok 条订阅" +
                                    (if (fail > 0) "，失败 $fail 条：$firstErr" else ""),
                                    Toast.LENGTH_LONG).show()
                                load()
                            }
                        }
                    }
                }
                choiceRow("从剪贴板导入") { importFromClipboard() }
                choiceRow("新建空白配置") { newBlankConfig() }
            }
        }
        if (!initialAdd) PanelCard {
            val list = profiles
            when {
                list == null -> LoadingRow()
                list.isEmpty() -> Text("暂无配置，点底部加号导入", color = TextSub)
                else -> list.forEachIndexed { idx, p ->
                    if (idx > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(BorderColor))
                    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    p.name, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold,
                                    color = TextMain, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    (if (p.active) "使用中" else "未启用") +
                                        if (p.updatedAt.isNotBlank()) " · ${p.updatedAt}" else "",
                                    fontSize = 11.5.sp, color = TextSub, maxLines = 1,
                                )
                            }
                            if (busyName == p.name) {
                                CircularProgressIndicator(
                                    color = Teal, modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!p.active) Chip("启用", false) {
                                act(p.name) {
                                    Api.request(
                                        "POST",
                                        "/api/profiles/" + Api.enc(p.name) + "/activate",
                                        JSONObject(), 60_000,
                                    )
                                    "已启用"
                                }
                            }
                            Chip("更新", false) {
                                act(p.name) {
                                    Api.request(
                                        "POST",
                                        "/api/profiles/" + Api.enc(p.name) + "/refresh",
                                        JSONObject(), 60_000,
                                    )
                                    "已更新"
                                }
                            }
                            Chip("配置表单", false) { formProfile = p }
                            Chip("编辑 YAML", false) {
                                editing = p; yaml = ""; yamlBusy = true
                                scope.launch {
                                    try {
                                        val data = Api.request(
                                            "GET",
                                            "/api/profiles/" + Api.enc(p.name) + "/raw",
                                        )
                                        yaml = data.optString("content", "")
                                    } catch (e: Exception) {
                                        showErrorToast(context, e); editing = null
                                    } finally { yamlBusy = false }
                                }
                            }
                            Chip("删除", false) { deleting = p }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

// ---------------------------------------------------------------- 代理

@Composable
fun NewProxiesContent(state: AppState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf<Set<String>>(emptySet()) }
    var switching by remember { mutableStateOf<String?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    var testingGroups by remember { mutableStateOf<Set<String>>(emptySet()) }
    var testingNodes by remember { mutableStateOf<Set<String>>(emptySet()) }
    var delayTick by remember { mutableStateOf(0) }
    val groups = NativePageState.proxyGroupsCache ?: emptyList()
    val delays = remember(delayTick) { NativePageState.proxyDelays }

    fun testGroup(g: ProxyGroup) {
        if (g.name in testingGroups) return
        testingGroups = testingGroups + g.name
        expanded = expanded + g.name
        scope.launch {
            try {
                val n = speedTestGroup(g, groups)
                if (n == 0) Toast.makeText(context, "没有可测试的节点", Toast.LENGTH_SHORT).show()
                else Toast.makeText(context, "测速完成", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) { showErrorToast(context, e) }
            finally { testingGroups = testingGroups - g.name; delayTick++ }
        }
    }
    fun testSingle(node: String) {
        if (node in testingNodes) return
        testingNodes = testingNodes + node; delayTick++
        scope.launch {
            try {
                val d = speedTestNode(node)
                if (d <= 0) Toast.makeText(context, "「$node」测速超时", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) { showErrorToast(context, e) }
            finally { testingNodes = testingNodes - node; delayTick++ }
        }
    }

    fun refresh() {
        if (refreshing) return
        refreshing = true
        scope.launch {
            try {
                val data = Api.request("GET", "/api/proxy-groups", timeoutMs = 8_000)
                val (list, delayMap) = parseProxyGroups(data, data.optString("mode", state.mode))
                if (list.isNotEmpty()) {
                    NativePageState.proxyGroupsCache = list
                    NativePageState.proxyGroupsAt = System.currentTimeMillis()
                    NativePageState.proxyGroupsGen = Api.generation()
                    NativePageState.proxyDelays = NativePageState.proxyDelays + delayMap
                }
            } catch (e: Exception) { showErrorToast(context, e) }
            finally { refreshing = false }
        }
    }
    LaunchedEffect(Unit) { if (groups.isEmpty()) refresh() }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                label = { Text("搜索节点") }, singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Chip(if (refreshing) "刷新中…" else "刷新", false) { refresh() }
        }
        if (groups.isEmpty()) {
            PanelCard {
                Text(
                    if (state.running) "节点加载中…" else "内核未运行，启动后显示策略组",
                    color = TextSub,
                )
            }
        }
        groups.forEach { g ->
            val nodes = if (query.isBlank()) g.all
            else g.all.filter { it.contains(query, ignoreCase = true) }
            if (query.isNotBlank() && nodes.isEmpty() &&
                !g.name.contains(query, ignoreCase = true)
            ) return@forEach
            val open = expanded.contains(g.name) || query.isNotBlank()
            PanelCard {
                Row(
                    Modifier.fillMaxWidth().clickable {
                        expanded = if (open && query.isBlank()) expanded - g.name
                        else expanded + g.name
                    },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GroupAvatar(g, sizeDp = 46)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            g.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                            color = TextMain, maxLines = 1,
                        )
                        Text(
                            "${g.now.ifBlank { "未选择" }} · ${g.all.size} 个节点",
                            fontSize = 12.sp, color = TextSub, maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        if (g.name in testingGroups) "测速中…" else "⚡测速",
                        fontSize = 12.sp, color = TealDark, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp))
                            .background(SoftColor)
                            .clickable(enabled = g.name !in testingGroups) { testGroup(g) }
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (open) "▴" else "▾", color = TextSub, fontSize = 16.sp)
                }
                if (open) {
                    nodes.forEach { node ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                .background(if (node == g.now) SoftColor else Color.Transparent)
                                .clickable {
                                    if (node != g.now && switching == null) {
                                        switching = node
                                        scope.launch {
                                            try {
                                                Api.request(
                                                    "PUT",
                                                    "/api/mihomo/proxies/" + Api.enc(g.name),
                                                    JSONObject().put("name", node),
                                                )
                                                state.egressTick++; state.nodeName = node
                                                NativePageState.proxyGroupsCache =
                                                    (NativePageState.proxyGroupsCache ?: emptyList())
                                                        .map {
                                                            if (it.name == g.name) it.copy(now = node)
                                                            else it
                                                        }
                                                Toast.makeText(
                                                    context, "已切换到 $node", Toast.LENGTH_SHORT
                                                ).show()
                                            } catch (e: Exception) {
                                                showErrorToast(context, e)
                                            } finally { switching = null }
                                        }
                                    }
                                }.padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                node, Modifier.weight(1f), fontSize = 14.sp, color = TextMain,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                fontWeight = if (node == g.now) FontWeight.Bold
                                else FontWeight.Normal,
                            )
                            delays[node]?.let { d ->
                                Text(
                                    when {
                                        d > 0 -> "$d ms"
                                        d == -1 -> "测速中"
                                        else -> "超时"
                                    },
                                    fontSize = 12.sp, color = TextSub,
                                )
                            }
                            if (node == g.now) Text("  ✓", color = Teal, fontWeight = FontWeight.Bold)
                            if (node !in setOf("DIRECT", "REJECT", "REJECT-DROP", "PASS", "COMPATIBLE")) {
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (node in testingNodes || delays[node] == -1) "测速中" else "⚡",
                                    fontSize = 13.sp, color = TealDark,
                                    modifier = Modifier.clip(RoundedCornerShape(8.dp))
                                        .background(SoftColor)
                                        .clickable(enabled = node !in testingNodes && delays[node] != -1) { testSingle(node) }
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                    if (nodes.isEmpty()) Text("无匹配节点", color = TextSub, fontSize = 13.sp)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

// ---------------------------------------------------------------- 设置 / 内核

@Composable
fun NewSettingsContent(state: AppState, onOpenPanel: (String) -> Unit) {
    var open by remember { mutableStateOf<String?>(null) }
    @Composable fun row(id:String,title:String,sub:String){
        val isOpen=open==id
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable{open=if(isOpen)null else id}.padding(vertical=11.dp),verticalAlignment=Alignment.CenterVertically){
            Column(Modifier.weight(1f)){Text(title,fontSize=15.sp,fontWeight=FontWeight.SemiBold,color=TextMain);Text(sub,fontSize=11.5.sp,color=TextSub)}
            Text(if(isOpen)"⌄" else "›",color=TextSub,fontSize=18.sp)
        }
        if(isOpen) Box(Modifier.padding(top=2.dp,bottom=12.dp)){
            when(id){
                "params"->KernelSettingsPage(state,{open=null},"params",true)
                "dns"->KernelSettingsPage(state,{open=null},"dns",true)
                "sniffer"->KernelSettingsPage(state,{open=null},"sniffer",true)
                "perapp"->PerAppProxyPage(state,{open=null},true)
                "options"->OptionsBody()
                "vpn"->NewVpnSettingsContent()
                "cores"->NewCoresContent(true)
                "general"->GeneralBody(true)
                "theme"->ThemePage({open=null},true)
                "about"->AboutPage({open=null},true)
            }
        }
    }
    @Composable fun div(){Box(Modifier.fillMaxWidth().height(1.dp).background(BorderColor))}
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)){
        Text("内核",fontSize=12.5.sp,fontWeight=FontWeight.SemiBold,color=TextSub)
        PanelCard{
            row("cores","内核管理","切换 / 删除内核")
        }
        Text("网络",fontSize=12.5.sp,fontWeight=FontWeight.SemiBold,color=TextSub)
        PanelCard{
            row("params","运行参数","端口、局域网、IPv6、日志");div()
            row("dns","DNS 设置","Fake-IP、上游 DNS、域名策略");div()
            row("sniffer","域名嗅探","TLS / HTTP / QUIC 域名");div()
            row("perapp","分应用代理","全部 / 仅选中走 / 选中不走");div()
            row("options","选项","跳过证书验证、阻止 QUIC、HTTP/2");div()
            row("vpn","VPN 设置","绕过私有网络、DNS 劫持、系统代理、IPv6")
        }
        Text("常规",fontSize=12.5.sp,fontWeight=FontWeight.SemiBold,color=TextSub)
        PanelCard{
            row("general","启动与后台","自启动、自动运行、按需运行");div()
            row("theme","主题","背景图、透明度、深浅色");div()
            row("about","关于","版本与免责声明")
        }
        Spacer(Modifier.height(8.dp))
    }
}


// VPN 设置五开关（设置里单一行展开，样式按截图：标题+副行+蓝色开关）
@Composable
fun NewVpnSettingsContent() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var values by remember { mutableStateOf<Map<String, Boolean>?>(null) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        try {
            val d = Api.request("GET", "/api/vpn-settings")
            values = listOf("bypass_private", "allow_bypass", "dns_hijack", "system_proxy", "allow_ipv6")
                .associateWith { d.optBoolean(it) }
        } catch (e: Exception) { showErrorToast(context, e) }
    }
    fun toggle(key: String, v: Boolean) {
        val cur = values ?: return
        values = cur + (key to v)
        busy = true
        scope.launch {
            try {
                Api.request("PUT", "/api/vpn-settings", JSONObject().put(key, v), 60_000)
                Toast.makeText(context, "已保存，重启生效", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                values = cur
                showErrorToast(context, e)
            } finally { busy = false }
        }
    }
    @Composable fun sw(key: String, title: String, sub: String) {
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextMain)
                Text(sub, fontSize = 12.sp, color = TextSub)
            }
            Switch(
                checked = values?.get(key) ?: false, enabled = values != null && !busy,
                onCheckedChange = { toggle(key, it) },
                colors = SwitchDefaults.colors(checkedTrackColor = Color(0xFF2F7CF6)),
            )
        }
    }
    if (values == null) LoadingRow() else Column {
        Text("VPN 隧道", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = TextSub)
        sw("bypass_private", "绕过私有网络", "排除局域网地址，不通过 VPN 路由")
        sw("allow_bypass", "允许应用绕过", "允许应用请求绕过 VPN 连接")
        sw("dns_hijack", "DNS 劫持", "接管所有 DNS 请求")
        sw("system_proxy", "系统代理", "配置系统级 HTTP 代理")
        sw("allow_ipv6", "允许 IPv6", "通过代理路由 IPv6 流量")
    }
}

private data class NewCore(
    val id: String, val name: String, val version: String,
    val size: Long, val preset: Boolean,
)

@Composable
fun NewCoresContent(embedded: Boolean = false) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var cores by remember { mutableStateOf<List<NewCore>?>(null) }
    var current by remember { mutableStateOf("") }
    var busyId by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<NewCore?>(null) }

    suspend fun load() {
        try {
            val data = Api.request("GET", "/api/cores")
            current = data.optString("current", "")
            val arr = data.optJSONArray("cores")
            val list = mutableListOf<NewCore>()
            if (arr != null) for (i in 0 until arr.length()) {
                val c = arr.optJSONObject(i) ?: continue
                list.add(
                    NewCore(
                        c.optString("id"), c.optString("name", "未命名内核"),
                        c.optString("version", ""), c.optLong("size", 0),
                        c.optBoolean("preset"),
                    )
                )
            }
            cores = list
        } catch (e: Exception) {
            cores = emptyList(); showErrorToast(context, e)
        }
    }
    LaunchedEffect(Unit) { load() }

    deleting?.let { c ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("删除内核") },
            text = { Text("确定删除「${c.name}」吗？") },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null; busyId = c.id
                    scope.launch {
                        try {
                            Api.request(
                                "DELETE", "/api/cores/" + Api.enc(c.id), null, 60_000,
                            )
                            Toast.makeText(context, "已删除", Toast.LENGTH_SHORT).show()
                            load()
                        } catch (e: Exception) { showErrorToast(context, e) }
                        finally { busyId = null }
                    }
                }) { Text("删除", color = Color(0xFFE5484D)) }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text("取消", color = TextSub) }
            },
        )
    }

    Column(
        // 塞进设置手风琴时外层已滚动，内层不能再套同向滚动（无限高度约束）
        if (embedded) Modifier.fillMaxWidth()
        else Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PanelCard {
            val list = cores
            when {
                list == null -> LoadingRow()
                list.isEmpty() -> Text("没有可用内核", color = TextSub)
                else -> list.forEachIndexed { idx, c ->
                    if (idx > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(BorderColor))
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                c.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                                color = TextMain, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                listOf(
                                    c.version, fmtBytes(c.size.toDouble()),
                                    if (c.preset) "内置" else "导入",
                                    if (c.id == current) "当前" else "",
                                ).filter { it.isNotBlank() }.joinToString(" · "),
                                fontSize = 11.5.sp, color = TextSub,
                            )
                        }
                        if (busyId == c.id) {
                            CircularProgressIndicator(color = Teal, modifier = Modifier.size(18.dp))
                        } else if (c.id != current) {
                            Chip("切换", false) {
                                busyId = c.id
                                scope.launch {
                                    try {
                                        val res = Api.request(
                                            "PUT", "/api/cores/current",
                                            JSONObject().put("id", c.id), 60_000,
                                        )
                                        Toast.makeText(
                                            context,
                                            if (res.optBoolean("restarting")) "已切换，内核重启中"
                                            else "已切换",
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                        load()
                                    } catch (e: Exception) { showErrorToast(context, e) }
                                    finally { busyId = null }
                                }
                            }
                            if (!c.preset) {
                                Spacer(Modifier.width(6.dp))
                                Chip("删除", false) { deleting = c }
                            }
                        } else {
                            Text("✓", color = Teal, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        }
                    }
                }
            }
        }
        Text("导入内核文件暂未迁入新面板。", fontSize = 11.5.sp, color = TextSub)
        Spacer(Modifier.height(8.dp))
    }
}

// ---------------------------------------------------------------- 实时流量
// 新首页删掉的实时流量/出口/延迟/内存 CPU 在此面板，底部第三键（流量柱）打开；
// 主页已有策略组，底部不再放代理。速率只在面板打开时每秒拉，关面板即停；
// 出口/延迟保持手动刷新，不自动查（省电决定）。

@Composable
fun NewLiveContent(state: AppState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var downRate by remember { mutableStateOf<Double?>(null) }
    var upRate by remember { mutableStateOf<Double?>(null) }
    var downTotal by remember { mutableStateOf(0.0) }
    var upTotal by remember { mutableStateOf(0.0) }
    var connCount by remember { mutableStateOf(0) }
    var history by remember { mutableStateOf<List<Double>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var egress by remember { mutableStateOf<JSONObject?>(null) }
    var egressBusy by remember { mutableStateOf(false) }
    var latency by remember { mutableStateOf<JSONObject?>(null) }
    var latencyBusy by remember { mutableStateOf(false) }

    // 前台守卫：开着面板切后台停采样，回前台续；prev 随 effect 重置，
    // 后台间隔不算进速率，不跳尖峰
    val foreground = rememberAppForeground()
    LaunchedEffect(foreground) {
        if (!foreground) return@LaunchedEffect
        var prevDown: Double? = null
        var prevUp: Double? = null
        var prevAt = 0L
        while (true) {
            try {
                val d = Api.request("GET", "/api/traffic-summary", timeoutMs = 4_000)
                val down = d.optDouble("downloadTotal", 0.0)
                val up = d.optDouble("uploadTotal", 0.0)
                val now = System.currentTimeMillis()
                val pd = prevDown
                val pu = prevUp
                if (pd != null && pu != null && prevAt > 0 && now > prevAt) {
                    val sec = (now - prevAt) / 1000.0
                    // 内核重启总量归零时差值为负，按 0 显示不跳负数
                    val dr = ((down - pd) / sec).coerceAtLeast(0.0)
                    downRate = dr
                    upRate = ((up - pu) / sec).coerceAtLeast(0.0)
                    history = (history + dr).takeLast(48)
                }
                prevDown = down; prevUp = up; prevAt = now
                downTotal = down; upTotal = up
                connCount = d.optInt("connections", 0)
                error = null
            } catch (e: Exception) {
                error = friendlyError(e)
            }
            delay(1000)
        }
    }

    val ov = state.overview
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!state.running) {
            PanelCard { Text("内核未运行，启动后显示实时速率。", color = TextSub, fontSize = 14.sp) }
        }
        PanelCard {
            Row(Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text("↓ 下载", fontSize = 12.5.sp, color = TextSub)
                    Text(
                        downRate?.let { fmtBytes(it) + "/s" } ?: "—",
                        fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Teal,
                    )
                    Text("累计 " + fmtBytes(downTotal), fontSize = 12.sp, color = TextSub)
                }
                Column(Modifier.weight(1f)) {
                    Text("↑ 上传", fontSize = 12.5.sp, color = TextSub)
                    Text(
                        upRate?.let { fmtBytes(it) + "/s" } ?: "—",
                        fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TextMain,
                    )
                    Text("累计 " + fmtBytes(upTotal), fontSize = 12.sp, color = TextSub)
                }
            }
            // 近 48 秒下载速率柱
            val max = (history.maxOrNull() ?: 0.0).coerceAtLeast(1.0)
            Row(
                Modifier.fillMaxWidth().height(64.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                if (history.isEmpty()) {
                    Text("正在采样…", fontSize = 12.sp, color = TextSub)
                } else {
                    history.forEach { v ->
                        Box(
                            Modifier.weight(1f)
                                .height((4 + 60 * (v / max)).toFloat().dp)
                                .clip(RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp))
                                .background(Teal.copy(alpha = 0.75f))
                        )
                    }
                }
            }
            Text(
                "连接 $connCount 个" +
                    (ov?.let {
                        " · 内存 ${it.optLong("mem_mib", 0)} MB" +
                            " · CPU ${String.format(java.util.Locale.US, "%.1f", it.optDouble("cpu", 0.0))}%"
                    } ?: ""),
                fontSize = 12.5.sp, color = TextSub,
            )
            if (error != null) Text(error!!, color = Color(0xFFE5484D), fontSize = 12.5.sp)
        }
        PanelCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("出口", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextMain,
                    modifier = Modifier.weight(1f))
                Chip(if (egressBusy) "查询中…" else "刷新", false) {
                    if (!egressBusy) {
                        egressBusy = true
                        scope.launch {
                            try {
                                egress = Api.request("GET", "/api/egress?refresh=1", timeoutMs = 15_000)
                            } catch (e: Exception) { showErrorToast(context, e) }
                            finally { egressBusy = false }
                        }
                    }
                }
            }
            val eg = egress
            if (eg == null) {
                Text("点刷新获取", fontSize = 13.5.sp, color = TextSub)
            } else {
                listOf("proxied" to "代理出口", "direct" to "直连出口").forEach { (key, label) ->
                    val o = eg.optJSONObject(key)
                    Text(
                        label + "：" + (o?.optString("ip", "")?.ifBlank { "—" } ?: "—") +
                            (o?.optString("label", "")?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                        fontSize = 13.5.sp, color = TextMain,
                    )
                }
            }
        }
        PanelCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("延迟", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextMain,
                    modifier = Modifier.weight(1f))
                Chip(if (latencyBusy) "测速中…" else "测延迟", false) {
                    if (!latencyBusy) {
                        latencyBusy = true
                        scope.launch {
                            try {
                                latency = Api.request("GET", "/api/latency", timeoutMs = 10_000)
                            } catch (e: Exception) { showErrorToast(context, e) }
                            finally { latencyBusy = false }
                        }
                    }
                }
            }
            val la = latency
            Row(Modifier.fillMaxWidth()) {
                listOf("baidu" to "百度", "cloudflare" to "Cloudflare", "google" to "Google")
                    .forEach { (key, label) ->
                        Column(Modifier.weight(1f)) {
                            Text(label, fontSize = 12.5.sp, color = TextSub)
                            Text(
                                when {
                                    la == null -> "—"
                                    la.isNull(key) -> "超时"
                                    else -> "${la.optLong(key, 0)} ms"
                                },
                                fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = TextMain,
                            )
                        }
                    }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}
