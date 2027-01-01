package com.mihomobox.app.nativeui

import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * 配置资源 / 扩展原生页（移植 旧版界面 renderResources / renderExtend 及各子页）。
 * 作用域按配置：右上「覆写」进当前配置资源，长按「扩展」进该订阅扩展；
 * 不再两个入口都开同一个全局覆写弹窗。
 * 接口：GET/PUT /api/resources?profile=、GET/PUT /api/global-rules、
 * POST /api/resources/script/check|fetch、POST /api/resources/icons/fetch。
 */

private val RULE_TYPES = listOf(
    "DOMAIN", "DOMAIN-SUFFIX", "DOMAIN-KEYWORD", "DOMAIN-REGEX", "DOMAIN-WILDCARD",
    "IP-CIDR", "IP-CIDR6", "GEOIP", "GEOSITE", "IP-ASN", "DST-PORT", "SRC-PORT",
    "IN-TYPE", "NETWORK", "PROCESS-NAME", "PROCESS-NAME-REGEX", "RULE-SET",
    "AND", "OR", "NOT",
)

private val RULE_PRESETS: List<Pair<String, List<String>>> = listOf(
    "屏蔽 QUIC" to listOf("AND,((NETWORK,UDP),(DST-PORT,443)),REJECT-DROP"),
    "屏蔽 STUN" to listOf("AND,((NETWORK,UDP),(DST-PORT,3478/19302)),REJECT-DROP"),
    "屏蔽 DNS over TLS" to listOf("DST-PORT,853,REJECT"),
    "防止代理回环" to listOf(
        "IP-CIDR,127.0.0.0/8,REJECT,no-resolve",
        "IP-CIDR,0.0.0.0/32,REJECT,no-resolve",
        "IP-CIDR6,::1/128,REJECT,no-resolve",
        "IP-CIDR6,::/128,REJECT,no-resolve",
        "AND,((IN-TYPE,TUN),(DST-PORT,853)),REJECT",
    ),
    "局域网直连" to listOf("GEOSITE,private,DIRECT", "GEOIP,LAN,DIRECT,no-resolve"),
    "Apple 与 Microsoft 直连" to listOf("GEOSITE,apple,DIRECT", "GEOSITE,microsoft,DIRECT"),
    "BT 下载直连" to listOf(
        "GEOSITE,category-public-tracker,DIRECT",
        "GEOSITE,category-pt,DIRECT",
        "PROCESS-NAME-REGEX,(?i)^(qbittorrent|transmission.*|deluge.*|aria2c|motrix|utorrent|bitcomet)(\\.exe)?$,DIRECT",
    ),
)

private fun parseRuleLine(line: String): JSONObject {
    val parts = line.split(",").toMutableList()
    val type = if (parts.isEmpty()) "" else parts.removeAt(0).trim()
    var noResolve = false
    if (parts.isNotEmpty() && parts.last().trim() == "no-resolve") {
        noResolve = true
        parts.removeAt(parts.lastIndex)
    }
    val target = if (parts.isEmpty()) "" else parts.removeAt(parts.lastIndex).trim()
    return JSONObject()
        .put("type", type)
        .put("value", parts.joinToString(",").trim())
        .put("target", target)
        .put("no_resolve", noResolve)
        .put("position", "prepend")
}

private fun JSONObject.deepCopy(): JSONObject = JSONObject(toString())

private fun JSONObject.arr(key: String): JSONArray =
    optJSONArray(key) ?: JSONArray().also { put(key, it) }

private fun JSONArray.objects(): List<JSONObject> =
    (0 until length()).mapNotNull { optJSONObject(it) }

private fun warningsText(res: JSONObject): String {
    val w = res.optJSONArray("warnings") ?: return ""
    if (w.length() == 0) return ""
    return (0 until w.length()).joinToString("；") { w.optString(it) }
}

@Composable
private fun ResTopBar(title: String, subtitle: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(38.dp).clip(androidx.compose.foundation.shape.CircleShape)
                .background(CardColor).clickable { onBack() },
            contentAlignment = Alignment.Center,
        ) { Text("‹", fontSize = 20.sp, color = TextMain, maxLines = 1) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextMain, maxLines = 1)
            if (subtitle.isNotBlank()) {
                Text(subtitle, fontSize = 12.sp, color = TextSub, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun ResMenuRow(label: String, count: Int?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }.padding(horizontal = 4.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 15.sp, color = TextMain, modifier = Modifier.weight(1f))
        if (count != null) {
            Text("$count", fontSize = 13.sp, color = TextSub)
            Spacer(Modifier.width(8.dp))
        }
        Text("›", fontSize = 18.sp, color = TextSub)
    }
}

@Composable
private fun ResItemRow(title: String, sub: String, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }.padding(horizontal = 4.dp, vertical = 10.dp),
    ) {
        Text(title, fontSize = 14.sp, color = TextMain, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (sub.isNotBlank()) {
            Text(sub, fontSize = 12.sp, color = TextSub, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * QX 规则行：内容左（粗）、类型紫徽章、策略橙徽章（FINAL 绿）、链图标，
 * 下方小字保留前置/后置与 no-resolve，行间发丝分隔线。只改样式，
 * 点击仍走原编辑弹窗，数据/保存逻辑不动。
 */
@Composable
private fun ResRuleRow(
    rule: JSONObject,
    meta: String,
    showDivider: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val type = rule.optString("type")
    val value = rule.optString("value")
    Column(modifier) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                .clickable { onClick() }.padding(horizontal = 4.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    value.ifBlank { type }, fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold, color = TextMain,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (meta.isNotBlank()) {
                    Text(
                        meta, fontSize = 11.5.sp, color = TextSub, maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 1.dp),
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            QxBadge(type, QxBadgeType)
            Spacer(Modifier.width(6.dp))
            QxBadge(rule.optString("target"), qxPolicyColor(type))
            Spacer(Modifier.width(8.dp))
            LineIcon(LineIconKind.CHAIN, color = TextSub, modifier = Modifier.size(16.dp))
        }
        if (showDivider) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(BorderColor))
        }
    }
}

@Composable
private fun ResSectionTitle(text: String) {
    Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextSub)
}

@Composable
private fun ResPrimaryButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(containerColor = Teal, contentColor = Color.White),
        modifier = Modifier.fillMaxWidth(),
    ) { Text(text, maxLines = 1) }
}

/** 通用字段弹窗：fields 为 (key, label, initial, multiline)。 */
@Composable
private fun ResEditDialog(
    title: String,
    fields: List<List<Any>>,
    canDelete: Boolean,
    busy: Boolean,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
    onSave: (Map<String, String>) -> Unit,
) {
    val values = remember {
        fields.associate { it[0] as String to mutableStateOf(it[2] as String) }
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                for (f in fields) {
                    val key = f[0] as String
                    val state = values[key]!!
                    OutlinedTextField(
                        value = state.value,
                        onValueChange = { state.value = it },
                        label = { Text(f[1] as String) },
                        singleLine = !(f[3] as Boolean),
                        minLines = if (f[3] as Boolean) 4 else 1,
                        modifier = Modifier.fillMaxWidth()
                            .then(if (f[3] as Boolean) Modifier.heightIn(min = 120.dp, max = 320.dp) else Modifier),
                        textStyle = if (f[3] as Boolean) {
                            androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                        } else {
                            androidx.compose.ui.text.TextStyle(fontSize = 14.sp)
                        },
                    )
                    Spacer(Modifier.height(10.dp))
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                onSave(values.mapValues { it.value.value })
            }) { Text(if (busy) "保存中…" else "保存", color = TealDark) }
        },
        dismissButton = {
            Row {
                if (canDelete) {
                    TextButton(enabled = !busy, onClick = onDelete) {
                        Text("删除", color = Color(0xFFC62828))
                    }
                }
                TextButton(enabled = !busy, onClick = onDismiss) { Text("取消", color = TextSub) }
            }
        },
    )
}

/** 选项行（规则类型/位置等）：点开列表选。 */
@Composable
private fun ResChoiceRow(label: String, value: String, options: List<String>, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column {
        Text(label, fontSize = 12.sp, color = TextSub)
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                .background(SoftColor).clickable { open = true }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(value, fontSize = 14.sp, color = TextMain, modifier = Modifier.weight(1f), maxLines = 1)
            Text("▾", color = TextSub)
        }
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(label) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    for (opt in options) {
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                .background(if (opt == value) SoftColor else Color.Transparent)
                                .clickable { open = false; onPick(opt) }
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(opt, color = TextMain, modifier = Modifier.weight(1f))
                            if (opt == value) Text("✓", color = TealDark, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { open = false }) { Text("取消", color = TextSub) }
            },
        )
    }
}

/**
 * @param profile 作用配置名，空串=当前启用配置（后端回填实际名）
 * @param extend true=扩展页（脚本选择+附加规则+全局规则控制），false=配置资源菜单
 * @param initialSection 首页大卡直达子页（如 rules=附加规则），返回先回菜单根页
 */
@Composable
fun ResourcesPage(
    profile: String,
    extend: Boolean,
    onBack: () -> Unit,
    initialSection: String? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var resProfile by remember { mutableStateOf(profile) }
    var resources by remember { mutableStateOf<JSONObject?>(null) }
    var savedCopy by remember { mutableStateOf<JSONObject?>(null) }
    var globalRules by remember { mutableStateOf<JSONObject?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    // 子页栈：menu/extend 为根，其余 rules/scripts/proxies/providers/filters/icons/globalrules
    var stack by remember {
        mutableStateOf(
            when {
                extend -> listOf("extend")
                initialSection == "rules" -> listOf("menu", "rules")
                else -> listOf("menu")
            }
        )
    }
    val section = stack.last()
    fun push(s: String) { stack = stack + s }
    fun pop() { if (stack.size > 1) stack = stack.dropLast(1) else onBack() }
    BackHandler { pop() }

    // 编辑弹窗状态：kind + index（-1 新建）
    var editKind by remember { mutableStateOf<String?>(null) }
    var editIndex by remember { mutableStateOf(-1) }
    var showPresets by remember { mutableStateOf(false) }
    var showScriptPicker by remember { mutableStateOf(false) }
    var showScriptUrl by remember { mutableStateOf(false) }
    var showIconAdd by remember { mutableStateOf(false) }
    var scriptImportExclusive by remember { mutableStateOf(false) }

    suspend fun loadAll() {
        try {
            val q = if (resProfile.isNotBlank()) "?profile=" + Api.enc(resProfile) else ""
            val data = Api.request("GET", "/api/resources" + q)
            val res = data.optJSONObject("resources") ?: JSONObject()
            resources = res
            savedCopy = res.deepCopy()
            val p = data.optString("profile", "")
            if (p.isNotBlank()) resProfile = p
            loadError = null
            try {
                val gq = if (resProfile.isNotBlank()) "?profile=" + Api.enc(resProfile) else ""
                globalRules = Api.request("GET", "/api/global-rules" + gq)
            } catch (e: Exception) {
                // 全局规则读不到不挡资源页
            }
        } catch (e: Exception) {
            loadError = friendlyError(e)
        }
    }

    LaunchedEffect(Unit) { loadAll() }

    /** 保存整份 resources；失败回滚到上次成功状态（同 旧版 saveResources）。 */
    suspend fun saveResources(next: JSONObject): Boolean {
        busy = true
        return try {
            val out = Api.request(
                "PUT", "/api/resources",
                JSONObject().put("profile", resProfile).put("resources", next), 60_000,
            )
            val fresh = out.optJSONObject("resources") ?: next
            resources = fresh
            savedCopy = fresh.deepCopy()
            val warn = warningsText(out)
            Toast.makeText(
                context,
                if (warn.isNotBlank()) warn
                else if (out.optBoolean("restarted")) "已保存并重启内核" else "已保存",
                if (warn.isNotBlank()) Toast.LENGTH_LONG else Toast.LENGTH_SHORT,
            ).show()
            true
        } catch (e: Exception) {
            resources = savedCopy?.deepCopy()
            showErrorToast(context, e)
            false
        } finally {
            busy = false
        }
    }

    fun mutate(block: (JSONObject) -> Unit) {
        // 保存中不接受新改动：整份 PUT 并发会乱序覆盖、回滚串扰。
        // busy 在启动协程前同步置位，关掉双击竞态窗口。
        if (busy) return
        val cur = resources ?: return
        busy = true
        val next = cur.deepCopy()
        block(next)
        resources = next
        scope.launch { saveResources(next) }
    }

    suspend fun saveGlobalRules(rules: JSONArray, disabled: List<Int>?): Boolean {
        busy = true
        return try {
            val out = Api.request(
                "PUT", "/api/global-rules",
                JSONObject().put("profile", resProfile).put("rules", rules), 60_000,
            )
            val nextDisabled = disabled
                ?: globalRules?.optJSONArray("disabled")?.let { a ->
                    (0 until a.length()).map { a.optInt(it) }
                } ?: emptyList()
            globalRules = JSONObject()
                .put("profile", out.optString("profile", resProfile))
                .put("rules", out.optJSONArray("rules") ?: rules)
                .put("disabled", JSONArray(nextDisabled))
            if (disabled != null) {
                val next = (resources ?: JSONObject()).deepCopy()
                next.put("disabled_global_rules", JSONArray(disabled))
                resources = next
                val saved = Api.request(
                    "PUT", "/api/resources",
                    JSONObject().put("profile", resProfile).put("resources", next), 60_000,
                )
                val fresh = saved.optJSONObject("resources") ?: next
                resources = fresh
                savedCopy = fresh.deepCopy()
            }
            val warn = warningsText(out)
            Toast.makeText(
                context,
                if (warn.isNotBlank()) warn
                else if (out.optBoolean("restarted")) "已保存并重启内核" else "已保存",
                if (warn.isNotBlank()) Toast.LENGTH_LONG else Toast.LENGTH_SHORT,
            ).show()
            true
        } catch (e: Exception) {
            showErrorToast(context, e)
            loadAll()
            false
        } finally {
            busy = false
        }
    }

    fun uniqueScriptName(base: String, list: List<JSONObject>): String {
        val names = list.map { it.optString("name") }
        val clean = base.trim().ifBlank { "脚本" }
        if (clean !in names) return clean
        var n = 2
        while ("$clean ($n)" in names) n++
        return "$clean ($n)"
    }

    suspend fun addScript(name: String, content: String, url: String, exclusive: Boolean) {
        Api.request(
            "POST", "/api/resources/script/check",
            JSONObject().put("content", content),
        )
        val cur = resources ?: return
        val next = cur.deepCopy()
        val list = next.arr("scripts")
        if (exclusive) {
            for (i in 0 until list.length()) list.optJSONObject(i)?.put("enabled", false)
        }
        val finalName = uniqueScriptName(name, list.objects())
        list.put(
            JSONObject().put("name", finalName).put("enabled", true)
                .put("content", content).put("url", url),
        )
        resources = next
        if (saveResources(next)) {
            Toast.makeText(context, "已导入并启用「$finalName」", Toast.LENGTH_SHORT).show()
        }
    }

    val scriptFilePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val (fileName, text) = withContext(Dispatchers.IO) {
                    var name = "脚本"
                    context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                        val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (i >= 0 && c.moveToFirst()) name = c.getString(i) ?: name
                    }
                    // 先查大小再读，避免大文件全量进内存才发现超限
                    val declaredSize = context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                        val i = c.getColumnIndex(OpenableColumns.SIZE)
                        if (i >= 0 && c.moveToFirst() && !c.isNull(i)) c.getLong(i) else -1L
                    } ?: -1L
                    if (declaredSize > 2 * 1024 * 1024) throw Exception("文件太大（上限 2MB）")
                    val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                        val buf = ByteArray(2 * 1024 * 1024 + 1)
                        var total = 0
                        while (total < buf.size) {
                            val n = input.read(buf, total, buf.size - total)
                            if (n < 0) break
                            total += n
                        }
                        buf.copyOf(total)
                    } ?: throw Exception("读取文件失败")
                    if (bytes.size > 2 * 1024 * 1024) throw Exception("文件太大（上限 2MB）")
                    name to bytes.toString(Charsets.UTF_8)
                }
                if (text.isBlank()) throw Exception("文件内容为空")
                addScript(
                    fileName.substringBeforeLast('.'), text, "",
                    exclusive = scriptImportExclusive,
                )
            } catch (e: Exception) {
                showErrorToast(context, e)
            }
        }
    }

    val title = when (section) {
        "menu" -> "配置资源"
        "extend" -> "扩展"
        "rules" -> "附加规则"
        "scripts" -> "脚本"
        "proxies" -> "代理"
        "providers" -> "规则集"
        "filters" -> "筛选"
        "icons" -> "图标集"
        "globalrules" -> "编辑全局规则"
        else -> "配置资源"
    }

    Column(
        Modifier.fillMaxSize().background(PageBg)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ResTopBar(
            title,
            if (resProfile.isNotBlank()) "当前配置 · $resProfile" else "",
        ) { pop() }

        val res = resources
        when {
            res == null && loadError == null -> WhiteCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(color = Teal, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("正在加载配置资源…", color = TextSub)
                }
            }
            res == null -> WhiteCard {
                Text(loadError ?: "加载失败", color = TextSub)
                Spacer(Modifier.height(10.dp))
                ResPrimaryButton("重试") { scope.launch { loadAll() } }
            }
            else -> Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (section) {
                    "menu" -> {
                        Text(
                            "仅作用于当前配置「${resProfile.ifBlank { "—" }}」，保存后会自动重新生成配置并重启内核。",
                            fontSize = 12.5.sp, color = TextSub,
                        )
                        ResSectionTitle("基础")
                        WhiteCard {
                            ResMenuRow("附加规则", res.arr("added_rules").length()) { push("rules") }
                            ResMenuRow("脚本", res.arr("scripts").length()) { push("scripts") }
                        }
                        ResSectionTitle("进阶")
                        WhiteCard {
                            ResMenuRow("代理", null) { push("proxies") }
                            ResMenuRow("规则集", res.arr("rule_providers").length()) { push("providers") }
                            ResMenuRow("筛选", res.arr("filters").length()) { push("filters") }
                            ResMenuRow("图标集", res.arr("icon_sets").length()) { push("icons") }
                        }
                        Text(
                            "这些资源作为覆盖层合并在订阅配置之上，不会改写原始 YAML；「编辑 YAML」里看到的仍是订阅原文。",
                            fontSize = 12.5.sp, color = TextSub,
                        )
                    }
                    "extend" -> {
                        val scripts = res.arr("scripts").objects()
                        val enabled = scripts.filter { it.optBoolean("enabled") }
                        val scriptLabel = when {
                            enabled.isEmpty() -> "无"
                            enabled.size > 1 -> "${enabled.size} 个脚本"
                            else -> enabled[0].optString("name").ifBlank { "未命名脚本" }
                        }
                        ResSectionTitle("脚本")
                        WhiteCard {
                            ResMenuRow("扩展脚本 · $scriptLabel", null) { showScriptPicker = true }
                            ResMenuRow("前往配置脚本", null) { push("scripts") }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("附加规则", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextMain)
                                Text("在脚本之后插入，排在配置规则前面", fontSize = 12.sp, color = TextSub)
                            }
                            TextButton(enabled = !busy, onClick = { showPresets = true }) {
                                Text("预设", color = TealDark)
                            }
                            TextButton(enabled = !busy, onClick = { editKind = "rule"; editIndex = -1 }) {
                                Text("＋ 添加", color = TealDark)
                            }
                        }
                        val rules = res.arr("added_rules").objects()
                        if (rules.isEmpty()) {
                            WhiteCard {
                                Text(
                                    "还没有附加规则。点击右上角 + 添加单条规则，或使用预设快速添加。",
                                    color = TextSub, fontSize = 13.sp,
                                )
                            }
                        } else {
                            WhiteCard {
                                rules.forEachIndexed { i, r ->
                                    ResRuleRow(
                                        rule = r,
                                        meta = (if (r.optString("position") == "append") "后置" else "前置") +
                                            if (r.optBoolean("no_resolve")) " · no-resolve" else "",
                                        showDivider = i < rules.lastIndex,
                                    ) { editKind = "rule"; editIndex = i }
                                }
                            }
                        }
                        val gRules = globalRules?.optJSONArray("rules")
                        val gTotal = gRules?.length() ?: 0
                        val gDisabled = globalRules?.optJSONArray("disabled")
                            ?.let { a -> (0 until a.length()).map { a.optInt(it) }.toSet() }
                            ?: emptySet()
                        WhiteCard {
                            ResMenuRow(
                                "控制全局附加规则",
                                if (gTotal > 0) gTotal - gDisabled.size else null,
                            ) { push("globalrules") }
                        }
                    }
                    "rules" -> {
                        ResPrimaryButton("＋ 添加规则", enabled = !busy) {
                            editKind = "rule"; editIndex = -1
                        }
                        val rules = res.arr("added_rules").objects()
                        if (rules.isEmpty()) {
                            WhiteCard {
                                Text(
                                    "还没有附加规则。前置规则插在订阅规则最前面，后置规则追加到最后。",
                                    color = TextSub, fontSize = 13.sp,
                                )
                            }
                        } else {
                            WhiteCard {
                                rules.forEachIndexed { i, r ->
                                    ResRuleRow(
                                        rule = r,
                                        meta = (if (r.optString("position") == "append") "后置" else "前置") +
                                            if (r.optBoolean("no_resolve")) " · no-resolve" else "",
                                        showDivider = i < rules.lastIndex,
                                    ) { editKind = "rule"; editIndex = i }
                                }
                            }
                        }
                        Text(
                            "规则格式为「类型,内容,目标」，例如 DOMAIN-SUFFIX,ads.example.com,REJECT。",
                            fontSize = 12.5.sp, color = TextSub,
                        )
                    }
                    "globalrules" -> {
                        WhiteCard {
                            ResMenuRow("前往配置附加规则", null) { push("rules") }
                        }
                        ResSectionTitle("全局附加规则")
                        ResPrimaryButton("＋ 添加全局规则", enabled = !busy) {
                            editKind = "grule"; editIndex = -1
                        }
                        val g = globalRules
                        val rules = g?.optJSONArray("rules")?.objects() ?: emptyList()
                        val disabled = g?.optJSONArray("disabled")
                            ?.let { a -> (0 until a.length()).map { a.optInt(it) }.toSet() }
                            ?: emptySet()
                        if (g == null) {
                            WhiteCard { Text("正在加载全局规则…", color = TextSub) }
                        } else if (rules.isEmpty()) {
                            WhiteCard {
                                Text(
                                    "还没有全局附加规则。全局规则对所有配置生效，可在这里为当前配置单独开关。",
                                    color = TextSub, fontSize = 13.sp,
                                )
                            }
                        } else {
                            WhiteCard {
                                rules.forEachIndexed { i, r ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Checkbox(
                                            checked = i !in disabled,
                                            enabled = !busy,
                                            onCheckedChange = { on ->
                                                val nextDisabled = if (on) {
                                                    disabled - i
                                                } else {
                                                    disabled + i
                                                }.sorted()
                                                scope.launch {
                                                    saveGlobalRules(
                                                        JSONArray(rules.map { it.deepCopy() }),
                                                        nextDisabled,
                                                    )
                                                }
                                            },
                                        )
                                        ResRuleRow(
                                            rule = r,
                                            meta = if (r.optBoolean("no_resolve")) {
                                                "no-resolve"
                                            } else {
                                                ""
                                            },
                                            showDivider = false,
                                            modifier = Modifier.weight(1f),
                                        ) { editKind = "grule"; editIndex = i }
                                        TextButton(
                                            enabled = !busy,
                                            onClick = {
                                                val next = rules.filterIndexed { idx, _ -> idx != i }
                                                val nextDisabled = disabled
                                                    .filter { it != i }
                                                    .map { if (it > i) it - 1 else it }
                                                    .sorted()
                                                scope.launch {
                                                    saveGlobalRules(
                                                        JSONArray(next.map { it.deepCopy() }),
                                                        nextDisabled,
                                                    )
                                                }
                                            },
                                        ) { Text("删除", color = Color(0xFFC62828)) }
                                    }
                                }
                            }
                        }
                        Text(
                            "全局附加规则插在所有配置的脚本之后、配置规则之前；开关只影响当前配置「${resProfile.ifBlank { "—" }}」。",
                            fontSize = 12.5.sp, color = TextSub,
                        )
                    }
                    else -> {
                        // scripts/proxies/providers/filters/icons 在下方同文件续写
                        ResOtherSections(
                            section = section,
                            res = res,
                            busy = busy,
                            onEdit = { kind, idx -> editKind = kind; editIndex = idx },
                            onMutate = { block -> mutate(block) },
                            onImportScriptFile = {
                                scriptImportExclusive = false
                                try { scriptFilePicker.launch(arrayOf("*/*")) }
                                catch (e: Exception) {
                                    Toast.makeText(context, "打不开文件选择器", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onImportScriptUrl = { showScriptUrl = true },
                            onAddIcon = { showIconAdd = true },
                            onSyncScript = { idx ->
                                scope.launch {
                                    try {
                                        val sc = res.arr("scripts").optJSONObject(idx)
                                            ?: return@launch
                                        val url = sc.optString("url")
                                        if (url.isBlank()) return@launch
                                        val fetched = Api.request(
                                            "POST", "/api/resources/script/fetch",
                                            JSONObject().put("url", url),
                                        )
                                        val content = fetched.optString("content")
                                        Api.request(
                                            "POST", "/api/resources/script/check",
                                            JSONObject().put("content", content),
                                        )
                                        mutate { next ->
                                            next.arr("scripts").optJSONObject(idx)
                                                ?.put("content", content)
                                        }
                                        Toast.makeText(context, "脚本已同步", Toast.LENGTH_SHORT).show()
                                    } catch (e: Exception) {
                                        showErrorToast(context, e)
                                    }
                                }
                            },
                        )
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    // ------------------------------------------------------------ 弹窗
    val resNow = resources
    if (resNow != null && (editKind == "rule" || editKind == "grule")) {
        val isGlobal = editKind == "grule"
        val list = if (isGlobal) {
            globalRules?.optJSONArray("rules")?.objects() ?: emptyList()
        } else {
            resNow.arr("added_rules").objects()
        }
        val editing = list.getOrNull(editIndex)
        var type by remember(editKind, editIndex) {
            mutableStateOf(editing?.optString("type")?.ifBlank { "DOMAIN-SUFFIX" } ?: "DOMAIN-SUFFIX")
        }
        var value by remember(editKind, editIndex) { mutableStateOf(editing?.optString("value") ?: "") }
        var target by remember(editKind, editIndex) {
            mutableStateOf(editing?.optString("target")?.ifBlank { "DIRECT" } ?: "DIRECT")
        }
        var noResolve by remember(editKind, editIndex) {
            mutableStateOf(editing?.optBoolean("no_resolve") == true)
        }
        var position by remember(editKind, editIndex) {
            mutableStateOf(if (editing?.optString("position") == "append") "append" else "prepend")
        }
        AlertDialog(
            onDismissRequest = { if (!busy) editKind = null },
            title = {
                Text(
                    when {
                        isGlobal && editing != null -> "编辑全局规则"
                        isGlobal -> "添加全局规则"
                        editing != null -> "编辑附加规则"
                        else -> "添加附加规则"
                    },
                )
            },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ResChoiceRow(
                        "规则类型", type,
                        if (type in RULE_TYPES) RULE_TYPES else listOf(type) + RULE_TYPES,
                    ) { type = it }
                    OutlinedTextField(
                        value = value, onValueChange = { value = it },
                        label = { Text("匹配内容") }, placeholder = { Text("example.com") },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = target, onValueChange = { target = it },
                        label = { Text("目标策略") },
                        placeholder = { Text("DIRECT / REJECT / 代理组名") },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                    if (!isGlobal) {
                        ResChoiceRow(
                            "插入位置",
                            if (position == "append") "后置（在订阅规则之后）" else "前置（在订阅规则之前）",
                            listOf("前置（在订阅规则之前）", "后置（在订阅规则之后）"),
                        ) { position = if (it.startsWith("后置")) "append" else "prepend" }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = noResolve, onCheckedChange = { noResolve = it })
                        Text(
                            "no-resolve（用于 IP-CIDR / GEOIP / RULE-SET 等）",
                            fontSize = 13.sp, color = TextMain,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    if (value.isBlank() || target.isBlank()) {
                        Toast.makeText(context, "请填写匹配内容和目标策略", Toast.LENGTH_SHORT).show()
                        return@TextButton
                    }
                    val item = JSONObject()
                        .put("type", type).put("value", value.trim())
                        .put("target", target.trim()).put("no_resolve", noResolve)
                        .put("position", if (isGlobal) "prepend" else position)
                    editKind = null
                    if (isGlobal) {
                        val next = list.map { it.deepCopy() }.toMutableList()
                        if (editing != null) next[editIndex] = item else next.add(item)
                        scope.launch { saveGlobalRules(JSONArray(next), null) }
                    } else {
                        mutate { next ->
                            val arr = next.arr("added_rules")
                            if (editing != null) arr.put(editIndex, item) else arr.put(item)
                        }
                    }
                }) { Text("保存", color = TealDark) }
            },
            dismissButton = {
                Row {
                    if (editing != null) {
                        TextButton(enabled = !busy, onClick = {
                            editKind = null
                            if (isGlobal) {
                                val next = list.filterIndexed { idx, _ -> idx != editIndex }
                                val disabled = globalRules?.optJSONArray("disabled")
                                    ?.let { a -> (0 until a.length()).map { a.optInt(it) } }
                                    ?: emptyList()
                                val nextDisabled = disabled.filter { it != editIndex }
                                    .map { if (it > editIndex) it - 1 else it }.sorted()
                                scope.launch {
                                    saveGlobalRules(JSONArray(next.map { it.deepCopy() }), nextDisabled)
                                }
                            } else {
                                mutate { next ->
                                    val arr = next.arr("added_rules")
                                    val kept = arr.objects()
                                        .filterIndexed { idx, _ -> idx != editIndex }
                                    next.put("added_rules", JSONArray(kept.map { it.deepCopy() }))
                                }
                            }
                        }) { Text("删除", color = Color(0xFFC62828)) }
                    }
                    TextButton(enabled = !busy, onClick = { editKind = null }) {
                        Text("取消", color = TextSub)
                    }
                }
            },
        )
    }

    if (resNow != null && editKind == "script") {
        val list = resNow.arr("scripts").objects()
        val editing = list.getOrNull(editIndex)
        var name by remember(editIndex) { mutableStateOf(editing?.optString("name") ?: "") }
        var enabled by remember(editIndex) {
            mutableStateOf(editing?.optBoolean("enabled") ?: true)
        }
        var url by remember(editIndex) { mutableStateOf(editing?.optString("url") ?: "") }
        var content by remember(editIndex) { mutableStateOf(editing?.optString("content") ?: "") }
        AlertDialog(
            onDismissRequest = { if (!busy) editKind = null },
            title = { Text(if (editing != null) "编辑脚本" else "新建脚本") },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = name, onValueChange = { name = it },
                        label = { Text("名称") }, placeholder = { Text("例如：Dance RS 覆写") },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = enabled, onCheckedChange = { enabled = it })
                        Text("启用", color = TextMain)
                    }
                    OutlinedTextField(
                        value = url, onValueChange = { url = it },
                        label = { Text("来源链接（可选，用于同步更新）") },
                        placeholder = { Text("https://example.com/override.js") },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = content, onValueChange = { content = it },
                        label = { Text("脚本内容（JS）") },
                        placeholder = { Text("function main(config) { return config; }") },
                        minLines = 6,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 360.dp),
                        textStyle = androidx.compose.ui.text.TextStyle(
                            fontFamily = FontFamily.Monospace, fontSize = 12.sp,
                        ),
                    )
                }
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    if (name.isBlank()) {
                        Toast.makeText(context, "请填写脚本名称", Toast.LENGTH_SHORT).show()
                        return@TextButton
                    }
                    if (content.isBlank()) {
                        Toast.makeText(context, "请填写脚本内容", Toast.LENGTH_SHORT).show()
                        return@TextButton
                    }
                    scope.launch {
                        try {
                            Api.request(
                                "POST", "/api/resources/script/check",
                                JSONObject().put("content", content),
                            )
                        } catch (e: Exception) {
                            showErrorToast(context, e)
                            return@launch
                        }
                        editKind = null
                        val item = JSONObject()
                            .put("name", name.trim()).put("enabled", enabled)
                            .put("content", content).put("url", url.trim())
                        // 保留 kind 等后端字段
                        editing?.optString("kind")?.takeIf { it.isNotBlank() }
                            ?.let { item.put("kind", it) }
                        mutate { next ->
                            val arr = next.arr("scripts")
                            if (editing != null) arr.put(editIndex, item) else arr.put(item)
                        }
                    }
                }) { Text("保存", color = TealDark) }
            },
            dismissButton = {
                Row {
                    if (editing != null) {
                        TextButton(enabled = !busy, onClick = {
                            editKind = null
                            mutate { next ->
                                val kept = next.arr("scripts").objects()
                                    .filterIndexed { idx, _ -> idx != editIndex }
                                next.put("scripts", JSONArray(kept.map { it.deepCopy() }))
                            }
                        }) { Text("删除", color = Color(0xFFC62828)) }
                    }
                    TextButton(enabled = !busy, onClick = { editKind = null }) {
                        Text("取消", color = TextSub)
                    }
                }
            },
        )
    }

    if (resNow != null && editKind == "provider") {
        val list = resNow.arr("rule_providers").objects()
        val editing = list.getOrNull(editIndex)
        ResEditDialog(
            title = if (editing != null) "编辑规则集" else "添加规则集",
            fields = listOf(
                listOf("name", "名称", editing?.optString("name") ?: "", false),
                listOf("type", "类型（http / file / inline）", editing?.optString("type")?.ifBlank { "http" } ?: "http", false),
                listOf("behavior", "Behavior（classical / domain / ipcidr）", editing?.optString("behavior")?.ifBlank { "classical" } ?: "classical", false),
                listOf("format", "格式（yaml / text / mrs）", editing?.optString("format")?.ifBlank { "yaml" } ?: "yaml", false),
                listOf("url", "URL（http 类型必填）", editing?.optString("url") ?: "", false),
                listOf("path", "文件路径（file 类型必填）", editing?.optString("path") ?: "", false),
                listOf(
                    "interval", "更新间隔（秒，可选）",
                    (editing?.optInt("interval", 86400) ?: 86400).toString(), false,
                ),
                listOf(
                    "payload", "内联内容（inline 类型，每行一条）",
                    editing?.optJSONArray("payload")?.let { a ->
                        (0 until a.length()).joinToString("\n") { a.optString(it) }
                    } ?: "", true,
                ),
            ),
            canDelete = editing != null,
            busy = busy,
            onDismiss = { editKind = null },
            onDelete = {
                editKind = null
                mutate { next ->
                    val kept = next.arr("rule_providers").objects()
                        .filterIndexed { idx, _ -> idx != editIndex }
                    next.put("rule_providers", JSONArray(kept.map { it.deepCopy() }))
                }
            },
            onSave = { v ->
                if (v["name"].isNullOrBlank()) {
                    Toast.makeText(context, "请填写规则集名称", Toast.LENGTH_SHORT).show()
                } else {
                    editKind = null
                    val item = JSONObject()
                        .put("name", v["name"]!!.trim())
                        .put("type", v["type"]!!.trim().ifBlank { "http" })
                        .put("behavior", v["behavior"]!!.trim().ifBlank { "classical" })
                        .put("format", v["format"]!!.trim().ifBlank { "yaml" })
                        .put("url", v["url"]!!.trim())
                        .put("path", v["path"]!!.trim())
                        .put("interval", v["interval"]!!.trim().toIntOrNull() ?: 0)
                        .put(
                            "payload",
                            JSONArray(
                                v["payload"]!!.lines().map { it.trim() }.filter { it.isNotEmpty() },
                            ),
                        )
                    mutate { next ->
                        val arr = next.arr("rule_providers")
                        if (editing != null) arr.put(editIndex, item) else arr.put(item)
                    }
                }
            },
        )
    }

    if (resNow != null && editKind == "filter") {
        val list = resNow.arr("filters").objects()
        val editing = list.getOrNull(editIndex)
        ResEditDialog(
            title = if (editing != null) "编辑筛选" else "添加筛选",
            fields = listOf(
                listOf("label", "名称", editing?.optString("label") ?: "", false),
                listOf("regex", "正则表达式", editing?.optString("regex") ?: "", false),
            ),
            canDelete = editing != null,
            busy = busy,
            onDismiss = { editKind = null },
            onDelete = {
                editKind = null
                mutate { next ->
                    val kept = next.arr("filters").objects()
                        .filterIndexed { idx, _ -> idx != editIndex }
                    next.put("filters", JSONArray(kept.map { it.deepCopy() }))
                }
            },
            onSave = { v ->
                val label = v["label"]!!.trim()
                val regex = v["regex"]!!.trim()
                when {
                    label.isEmpty() || regex.isEmpty() ->
                        Toast.makeText(context, "请填写名称和正则表达式", Toast.LENGTH_SHORT).show()
                    runCatching { Regex(regex, RegexOption.IGNORE_CASE) }.isFailure ->
                        Toast.makeText(context, "正则表达式无效", Toast.LENGTH_SHORT).show()
                    else -> {
                        editKind = null
                        val item = JSONObject().put("label", label).put("regex", regex)
                        mutate { next ->
                            val arr = next.arr("filters")
                            if (editing != null) arr.put(editIndex, item) else arr.put(item)
                        }
                    }
                }
            },
        )
    }

    if (showPresets && resNow != null) {
        val picked = remember { mutableStateOf<Set<Int>>(emptySet()) }
        AlertDialog(
            onDismissRequest = { showPresets = false },
            title = { Text("规则预设") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    RULE_PRESETS.forEachIndexed { i, preset ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    picked.value = if (i in picked.value) {
                                        picked.value - i
                                    } else {
                                        picked.value + i
                                    }
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = i in picked.value,
                                onCheckedChange = { on ->
                                    picked.value = if (on) picked.value + i else picked.value - i
                                },
                            )
                            Column(Modifier.weight(1f)) {
                                Text(preset.first, color = TextMain, fontSize = 14.sp)
                                Text(
                                    preset.second.joinToString("\n"),
                                    color = TextSub, fontSize = 11.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    if (picked.value.isEmpty()) {
                        Toast.makeText(context, "请选择至少一个预设", Toast.LENGTH_SHORT).show()
                        return@TextButton
                    }
                    showPresets = false
                    mutate { next ->
                        val arr = next.arr("added_rules")
                        picked.value.sorted().forEach { i ->
                            RULE_PRESETS[i].second.forEach { line -> arr.put(parseRuleLine(line)) }
                        }
                    }
                }) { Text("添加所选", color = TealDark) }
            },
            dismissButton = {
                TextButton(onClick = { showPresets = false }) { Text("取消", color = TextSub) }
            },
        )
    }

    if (showScriptPicker && resNow != null) {
        val scripts = resNow.arr("scripts").objects()
        val current = scripts.indexOfFirst { it.optBoolean("enabled") }
        AlertDialog(
            onDismissRequest = { showScriptPicker = false },
            title = { Text("扩展脚本") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    ResItemRow("无", if (current < 0) "当前" else "") {
                        showScriptPicker = false
                        mutate { next ->
                            next.arr("scripts").objects().forEach { it.put("enabled", false) }
                        }
                    }
                    scripts.forEachIndexed { i, sc ->
                        ResItemRow(
                            sc.optString("name").ifBlank { "脚本 ${i + 1}" },
                            if (i == current) "当前" else "",
                        ) {
                            showScriptPicker = false
                            mutate { next ->
                                next.arr("scripts").objects()
                                    .forEachIndexed { idx, s -> s.put("enabled", idx == i) }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Row {
                    TextButton(enabled = !busy, onClick = {
                        showScriptPicker = false
                        scriptImportExclusive = true
                        try { scriptFilePicker.launch(arrayOf("*/*")) }
                        catch (e: Exception) {
                            Toast.makeText(context, "打不开文件选择器", Toast.LENGTH_SHORT).show()
                        }
                    }) { Text("导入文件", color = TealDark) }
                    TextButton(onClick = {
                        showScriptPicker = false
                        push("scripts")
                    }) { Text("管理脚本", color = TealDark) }
                }
            },
            dismissButton = {
                TextButton(onClick = { showScriptPicker = false }) {
                    Text("取消", color = TextSub)
                }
            },
        )
    }

    if (showScriptUrl) {
        var url by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { if (!busy) showScriptUrl = false },
            title = { Text("从链接导入脚本") },
            text = {
                OutlinedTextField(
                    value = url, onValueChange = { url = it },
                    label = { Text("脚本 URL（.js 文件地址）") },
                    placeholder = { Text("https://example.com/override.js") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    val u = url.trim()
                    if (u.isEmpty()) {
                        Toast.makeText(context, "请填写脚本链接", Toast.LENGTH_SHORT).show()
                        return@TextButton
                    }
                    scope.launch {
                        try {
                            val fetched = Api.request(
                                "POST", "/api/resources/script/fetch",
                                JSONObject().put("url", u),
                            )
                            showScriptUrl = false
                            addScript(
                                fetched.optString("name").ifBlank {
                                    u.substringBefore("?").substringAfterLast("/")
                                        .substringBeforeLast(".")
                                },
                                fetched.optString("content"), u,
                                exclusive = false,
                            )
                        } catch (e: Exception) {
                            showErrorToast(context, e)
                        }
                    }
                }) { Text("导入", color = TealDark) }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { showScriptUrl = false }) {
                    Text("取消", color = TextSub)
                }
            },
        )
    }

    if (showIconAdd) {
        var url by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { if (!busy) showIconAdd = false },
            title = { Text("添加图标集") },
            text = {
                Column {
                    OutlinedTextField(
                        value = url, onValueChange = { url = it },
                        label = { Text("图标集地址") },
                        placeholder = { Text("https://example.com/icons.json") },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "会下载并解析图标集 JSON，添加完成后节点按名称匹配显示图标。",
                        fontSize = 12.5.sp, color = TextSub,
                    )
                }
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    val u = url.trim()
                    if (u.isEmpty()) {
                        Toast.makeText(context, "请填写图标集地址", Toast.LENGTH_SHORT).show()
                        return@TextButton
                    }
                    scope.launch {
                        try {
                            val data = Api.request(
                                "POST", "/api/resources/icons/fetch",
                                JSONObject().put("url", u), timeoutMs = 90_000,
                            )
                            showIconAdd = false
                            mutate { next ->
                                next.arr("icon_sets").put(
                                    JSONObject()
                                        .put("name", data.optString("name").ifBlank { "图标集" })
                                        .put("url", u)
                                        .put("icons", data.optJSONArray("icons") ?: JSONArray()),
                                )
                            }
                        } catch (e: Exception) {
                            showErrorToast(context, e)
                        }
                    }
                }) { Text("获取并添加", color = TealDark) }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { showIconAdd = false }) {
                    Text("取消", color = TextSub)
                }
            },
        )
    }
}

@Composable
private fun ResOtherSections(
    section: String,
    res: JSONObject,
    busy: Boolean,
    onEdit: (String, Int) -> Unit,
    onMutate: ((JSONObject) -> Unit) -> Unit,
    onImportScriptFile: () -> Unit,
    onImportScriptUrl: () -> Unit,
    onAddIcon: () -> Unit,
    onSyncScript: (Int) -> Unit,
) {
    when (section) {
        "scripts" -> {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onImportScriptFile, enabled = !busy,
                    colors = ButtonDefaults.buttonColors(containerColor = Teal, contentColor = Color.White),
                    modifier = Modifier.weight(1f),
                ) { Text("导入文件", maxLines = 1) }
                OutlinedButton(
                    onClick = onImportScriptUrl, enabled = !busy,
                    modifier = Modifier.weight(1f),
                ) { Text("从链接导入", maxLines = 1, color = TealDark) }
                OutlinedButton(
                    onClick = { onEdit("script", -1) }, enabled = !busy,
                    modifier = Modifier.weight(1f),
                ) { Text("新建脚本", maxLines = 1, color = TealDark) }
            }
            val list = res.arr("scripts").objects()
            if (list.isEmpty()) {
                WhiteCard {
                    Text(
                        "还没有覆写脚本。支持上传 .js 文件、从链接导入或手写 JS，避免手动复制导致格式错乱。",
                        color = TextSub, fontSize = 13.sp,
                    )
                }
            } else {
                WhiteCard {
                    list.forEachIndexed { i, sc ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Switch(
                                checked = sc.optBoolean("enabled"),
                                enabled = !busy,
                                onCheckedChange = { on ->
                                    onMutate { next ->
                                        next.arr("scripts").optJSONObject(i)?.put("enabled", on)
                                    }
                                },
                            )
                            Column(
                                Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                                    .clickable { onEdit("script", i) }
                                    .padding(horizontal = 6.dp, vertical = 10.dp),
                            ) {
                                Text(
                                    sc.optString("name").ifBlank { "脚本 ${i + 1}" } +
                                        if (sc.optString("url").isNotBlank()) " · 远程" else " · 本地",
                                    fontSize = 14.sp, color = TextMain,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    (if (sc.optBoolean("enabled")) "已启用" else "未启用") +
                                        " · ${sc.optString("content").length} 字符",
                                    fontSize = 12.sp, color = TextSub,
                                )
                            }
                            if (sc.optString("url").isNotBlank()) {
                                TextButton(enabled = !busy, onClick = { onSyncScript(i) }) {
                                    Text("同步", color = TealDark)
                                }
                            }
                            TextButton(
                                enabled = !busy && i > 0,
                                onClick = {
                                    onMutate { next ->
                                        val arr = next.arr("scripts")
                                        val items = arr.objects().map { it.deepCopy() }.toMutableList()
                                        val tmp = items[i - 1]
                                        items[i - 1] = items[i]
                                        items[i] = tmp
                                        next.put("scripts", JSONArray(items))
                                    }
                                },
                            ) { Text("上移", color = TealDark) }
                            TextButton(
                                enabled = !busy,
                                onClick = {
                                    onMutate { next ->
                                        val kept = next.arr("scripts").objects()
                                            .filterIndexed { idx, _ -> idx != i }
                                        next.put("scripts", JSONArray(kept.map { it.deepCopy() }))
                                    }
                                },
                            ) { Text("删除", color = Color(0xFFC62828)) }
                        }
                    }
                }
            }
            Text(
                "启用的脚本按从上到下顺序执行 main(config)，停用的脚本不参与合成。上传 .js 文件可完整保留缩进与换行。",
                fontSize = 12.5.sp, color = TextSub,
            )
        }
        "proxies" -> {
            var proxies by remember(res.optString("proxies")) {
                mutableStateOf(res.optString("proxies"))
            }
            var groups by remember(res.optString("proxy_groups")) {
                mutableStateOf(res.optString("proxy_groups"))
            }
            WhiteCard {
                Text("自定义节点", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextMain)
                Text(
                    "YAML 列表，追加到 proxies；与订阅里同名的节点会被覆盖。",
                    fontSize = 12.5.sp, color = TextSub,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = proxies, onValueChange = { proxies = it },
                    placeholder = {
                        Text("proxies:\n  - name: 我的节点\n    type: socks5\n    server: 1.2.3.4\n    port: 1080")
                    },
                    minLines = 5,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp, max = 320.dp),
                    textStyle = androidx.compose.ui.text.TextStyle(
                        fontFamily = FontFamily.Monospace, fontSize = 12.sp,
                    ),
                )
            }
            WhiteCard {
                Text("自定义代理组", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextMain)
                Text(
                    "YAML 列表，追加到 proxy-groups；同名代理组会覆盖订阅里的同名组。",
                    fontSize = 12.5.sp, color = TextSub,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = groups, onValueChange = { groups = it },
                    placeholder = {
                        Text("proxy-groups:\n  - name: 我的组\n    type: select\n    proxies:\n      - 我的节点\n      - DIRECT")
                    },
                    minLines = 5,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp, max = 320.dp),
                    textStyle = androidx.compose.ui.text.TextStyle(
                        fontFamily = FontFamily.Monospace, fontSize = 12.sp,
                    ),
                )
            }
            ResPrimaryButton("保存", enabled = !busy) {
                onMutate { next ->
                    next.put("proxies", proxies)
                    next.put("proxy_groups", groups)
                }
            }
        }
        "providers" -> {
            ResPrimaryButton("＋ 添加规则集", enabled = !busy) { onEdit("provider", -1) }
            val list = res.arr("rule_providers").objects()
            if (list.isEmpty()) {
                WhiteCard {
                    Text(
                        "还没有规则集。规则集可在附加规则里通过 RULE-SET,名称,策略 引用。",
                        color = TextSub, fontSize = 13.sp,
                    )
                }
            } else {
                WhiteCard {
                    list.forEachIndexed { i, rp ->
                        val src = when (rp.optString("type")) {
                            "http" -> rp.optString("url")
                            "file" -> rp.optString("path")
                            else -> "内联 ${rp.optJSONArray("payload")?.length() ?: 0} 条"
                        }
                        ResItemRow(
                            "${rp.optString("name")}  ${rp.optString("behavior")} / ${rp.optString("format")}",
                            src.ifBlank { "—" },
                        ) { onEdit("provider", i) }
                    }
                }
            }
        }
        "filters" -> {
            ResPrimaryButton("＋ 添加筛选", enabled = !busy) { onEdit("filter", -1) }
            val list = res.arr("filters").objects()
            if (list.isEmpty()) {
                WhiteCard {
                    Text(
                        "还没有筛选项。筛选项会显示在「代理」页顶部，点击后只显示名称匹配正则的节点。",
                        color = TextSub, fontSize = 13.sp,
                    )
                }
            } else {
                WhiteCard {
                    list.forEachIndexed { i, f ->
                        ResItemRow(f.optString("label"), f.optString("regex")) {
                            onEdit("filter", i)
                        }
                    }
                }
            }
            Text("正则为 JS 正则，例如 (?i)hk|香港。", fontSize = 12.5.sp, color = TextSub)
        }
        "icons" -> {
            ResPrimaryButton("＋ 添加图标集", enabled = !busy) { onAddIcon() }
            val list = res.arr("icon_sets").objects()
            if (list.isEmpty()) {
                WhiteCard {
                    Text(
                        "还没有图标集。添加后，「代理」页里名称匹配的节点会显示对应图标。",
                        color = TextSub, fontSize = 13.sp,
                    )
                }
            } else {
                WhiteCard {
                    list.forEachIndexed { i, set ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    set.optString("name").ifBlank { "图标集 ${i + 1}" },
                                    fontSize = 14.sp, color = TextMain,
                                )
                                Text(
                                    "${set.optJSONArray("icons")?.length() ?: 0} 个图标" +
                                        set.optString("url").let { if (it.isBlank()) "" else " · $it" },
                                    fontSize = 12.sp, color = TextSub,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                            TextButton(
                                enabled = !busy,
                                onClick = {
                                    onMutate { next ->
                                        val kept = next.arr("icon_sets").objects()
                                            .filterIndexed { idx, _ -> idx != i }
                                        next.put("icon_sets", JSONArray(kept.map { it.deepCopy() }))
                                    }
                                },
                            ) { Text("删除", color = Color(0xFFC62828)) }
                        }
                    }
                }
            }
            Text(
                "图标集使用 Quantumult X 图标集 JSON 格式：{\"name\": \"...\", \"icons\": [{\"name\": \"...\", \"url\": \"...\"}]}。",
                fontSize = 12.5.sp, color = TextSub,
            )
        }
    }
}
