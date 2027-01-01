package com.mihomobox.app.nativeui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

// ---------------------------------------------------------------- 配置表单
//
// 订阅编辑整页 + 十区可视化表单。数据走后端 structure 接口：
// GET 整份十区（保序，见 OrderedJson），分区页草稿模式——改动只落
// 本地草稿，顶栏「保存」才 PUT 整区提交；校验失败后端 400 带
// errors[] 逐条展示、草稿不丢；成功 warnings 展示；undo 一步撤销
// 上一次 structure 保存。所有控件都真改草稿真保存，没有假开关。

private enum class SectionKind { OBJ, LIST_OBJ, MAP_OBJ, MAP_RULES, RULES }

private data class SectionMeta(
    val key: String,
    val title: String,
    val kind: SectionKind,
    val commonKeys: List<String> = emptyList(),
)

private val SECTION_METAS = listOf(
    SectionMeta(
        "global", "全局", SectionKind.OBJ,
        listOf(
            "mixed-port", "port", "socks-port", "redir-port", "tproxy-port",
            "allow-lan", "bind-address", "mode", "log-level", "ipv6",
            "external-controller", "secret", "unified-delay", "tcp-concurrent",
            "find-process-mode", "global-client-fingerprint",
            "keep-alive-interval", "keep-alive-idle", "disable-keep-alive",
        ),
    ),
    SectionMeta(
        "dns", "DNS", SectionKind.OBJ,
        listOf(
            "enable", "listen", "ipv6", "enhanced-mode", "fake-ip-range",
            "use-hosts", "use-system-hosts", "respect-rules",
            "default-nameserver", "nameserver", "fallback",
            "proxy-server-nameserver", "direct-nameserver",
            "fake-ip-filter", "nameserver-policy",
        ),
    ),
    SectionMeta(
        "sniffer", "域名嗅探", SectionKind.OBJ,
        listOf(
            "enable", "force-dns-mapping", "parse-pure-ip",
            "override-destination", "sniff", "force-domain", "skip-domain",
        ),
    ),
    SectionMeta(
        "listeners", "入站", SectionKind.LIST_OBJ,
        listOf("name", "type", "listen", "port", "proxy", "udp"),
    ),
    SectionMeta(
        "proxies", "出站代理", SectionKind.LIST_OBJ,
        listOf(
            "name", "type", "server", "port", "uuid", "password", "cipher",
            "username", "network", "tls", "sni", "servername", "udp",
            "skip-cert-verify", "dialer-proxy",
        ),
    ),
    SectionMeta(
        "proxy-providers", "代理集合", SectionKind.MAP_OBJ,
        listOf("type", "url", "path", "interval", "proxy", "health-check", "filter"),
    ),
    SectionMeta(
        "proxy-groups", "代理组", SectionKind.LIST_OBJ,
        listOf(
            "name", "type", "proxies", "use", "url", "interval", "tolerance",
            "lazy", "filter", "exclude-filter", "exclude-type", "icon",
        ),
    ),
    SectionMeta("rules", "路由规则", SectionKind.RULES),
    SectionMeta(
        "rule-providers", "规则集合", SectionKind.MAP_OBJ,
        listOf("type", "behavior", "format", "url", "path", "interval", "proxy"),
    ),
    SectionMeta("sub-rules", "子规则", SectionKind.MAP_RULES),
)

/** 表单专用小图标（Pages 的 LineIcon 没有上/下/加/搜索）。 */
@Composable
private fun FormIcon(kind: String, tint: Color, size: androidx.compose.ui.unit.Dp = 18.dp) {
    Canvas(Modifier.size(size)) {
        val u = this.size.minDimension / 24f
        val stroke = Stroke(width = 1.8f * u, cap = StrokeCap.Round)
        fun pt(x: Float, y: Float) = Offset(x * u, y * u)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
            drawLine(tint, pt(x1, y1), pt(x2, y2), strokeWidth = 1.8f * u, cap = StrokeCap.Round)
        fun poly(vararg pts: Pair<Float, Float>) {
            val path = androidx.compose.ui.graphics.Path()
            pts.forEachIndexed { i, (x, y) ->
                if (i == 0) path.moveTo(x * u, y * u) else path.lineTo(x * u, y * u)
            }
            drawPath(path, tint, style = stroke)
        }
        when (kind) {
            "up" -> poly(6f to 15f, 12f to 9f, 18f to 15f)
            "down" -> poly(6f to 9f, 12f to 15f, 18f to 9f)
            "plus" -> { line(12f, 5f, 12f, 19f); line(5f, 12f, 19f, 12f) }
            "x" -> { line(6f, 6f, 18f, 18f); line(18f, 6f, 6f, 18f) }
            "search" -> {
                drawCircle(tint, 6f * u, pt(11f, 11f), style = stroke)
                line(15.5f, 15.5f, 20f, 20f)
            }
            "warn" -> {
                poly(12f to 4f, 21f to 20f, 3f to 20f, 12f to 4f)
                line(12f, 10f, 12f, 15f)
                drawCircle(tint, 0.9f * u, pt(12f, 17.5f))
            }
            "undo" -> {
                drawArc(
                    tint, startAngle = -60f, sweepAngle = -240f, useCenter = false,
                    topLeft = pt(5f, 5f),
                    size = androidx.compose.ui.geometry.Size(14f * u, 14f * u),
                    style = stroke,
                )
                poly(4f to 4f, 4f to 9f, 9f to 9f)
            }
            else -> drawCircle(tint, 8f * u, pt(12f, 12f), style = stroke)
        }
    }
}

@Composable
private fun EditorTopBar(
    title: String,
    subtitle: String = "",
    onBack: () -> Unit,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(38.dp).clip(RoundedCornerShape(50))
                .background(SoftColor.copy(alpha = 0.55f))
                .clickable { onBack() },
            contentAlignment = Alignment.Center,
        ) { LineIcon("back", TextMain, 18.dp) }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = TextMain,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    subtitle, fontSize = 12.sp, color = TextSub,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing()
    }
}

@Composable
private fun NoticeBox(lines: List<String>, danger: Boolean) {
    if (lines.isEmpty()) return
    val tint = if (danger) Color(0xFFC62828) else Color(0xFFB26A00)
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(tint.copy(alpha = 0.10f))
            .border(1.dp, tint.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        lines.forEach { line ->
            Row {
                FormIcon("warn", tint, 15.dp)
                Spacer(Modifier.width(7.dp))
                Text(line, fontSize = 13.sp, color = TextMain, modifier = Modifier.weight(1f))
            }
        }
    }
}

/** 覆写注入条目（只读展示，不进草稿）。members 后端可能给计数或名字列表，两种都收。 */
private class InjectedItem(
    val name: String,
    val type: String,
    val memberCount: Int = -1,
    val includeAll: Boolean = false,
)

private class RuntimeGroup(val name: String, val type: String, val memberCount: Int = -1)

/**
 * effective：覆写/resources 注入后的生效视图（后端新增字段，旧后端
 * 缺失时全默认空，界面退回原文计数）。只读展示，绝不写进草稿——
 * 用户节点由覆写注入时，原文计数为 0 也能看到生效数与注入清单。
 */
private class EffectiveData(
    val counts: Map<String, Int> = emptyMap(),
    val overridePresent: Boolean = false,
    val overrideEnabled: Boolean = false,
    val overrideKind: String = "",
    val overrideName: String = "",
    val resourcesPresent: Boolean = false,
    val warnings: List<String> = emptyList(),
    val injected: Map<String, List<InjectedItem>> = emptyMap(),
    val injectedRulesRaw: Int = 0,
    val injectedRulesEffective: Int = 0,
    val runtimePresent: Boolean = false,
    val runtimeNodeCount: Int = 0,
    val runtimeNodes: List<String> = emptyList(),
    val runtimeGroups: List<RuntimeGroup> = emptyList(),
) {
    /** 某区覆写注入数；rules 没有条目清单，用生效-原文差。 */
    fun injectedCount(key: String): Int =
        if (key == "rules") injectedRulesEffective - injectedRulesRaw
        else injected[key]?.size ?: 0

    val hasInjection: Boolean
        get() = injected.values.any { it.isNotEmpty() } ||
            injectedRulesEffective != injectedRulesRaw

    /** 表单卡顶部要不要换成覆写注入说明（无注入保持原文案）。 */
    val showOverrideNotice: Boolean
        get() = hasInjection || resourcesPresent ||
            (overridePresent && overrideEnabled) || warnings.isNotEmpty()
}

/** structure GET 的解析结果。 */
private class StructureData(
    val active: Boolean,
    val counts: Map<String, Int>,
    val sections: JObj,
    val notes: Map<String, String>,
    val localEditsPresent: Boolean,
    val localEditsSections: List<String>,
    val localEditsWarning: String,
    val undoAvailable: Boolean,
    val effective: EffectiveData,
)

private fun parseStructure(root: JObj): StructureData {
    val countsObj = root.get("counts") as? JObj
    val counts = SECTION_METAS.associate { meta ->
        meta.key to ((countsObj?.get(meta.key) as? JNum)?.toLongOrNull()?.toInt() ?: 0)
    }
    val notesObj = root.get("notes") as? JObj
    val notes = notesObj?.entries?.mapNotNull { (k, v) ->
        (v as? JStr)?.let { k to it.value }
    }?.toMap() ?: emptyMap()
    val le = root.get("local_edits") as? JObj
    return StructureData(
        active = root.bool("active"),
        counts = counts,
        sections = root.get("sections") as? JObj ?: JObj(),
        notes = notes,
        localEditsPresent = le?.bool("present") ?: false,
        localEditsSections = ((le?.get("sections") as? JArr)?.items
            ?.mapNotNull { (it as? JStr)?.value } ?: emptyList()),
        localEditsWarning = le?.str("warning") ?: "",
        undoAvailable = le?.bool("undo_available") ?: false,
        effective = parseEffective(root, counts),
    )
}

private fun jInt(v: JVal?): Int? = (v as? JNum)?.toLongOrNull()?.toInt()

private fun jStrList(v: JVal?): List<String> =
    ((v as? JArr)?.items?.mapNotNull { (it as? JStr)?.value } ?: emptyList())

/** members 计数或名字列表都收，缺失/形态不对记 -1（不显示）。 */
private fun memberCountOf(v: JVal?): Int = when (v) {
    is JNum -> v.toLongOrNull()?.toInt() ?: -1
    is JArr -> v.items.size
    else -> -1
}

private fun parseInjectedItems(v: JVal?): List<InjectedItem> =
    ((v as? JArr)?.items ?: emptyList()).mapNotNull { item ->
        val o = item as? JObj ?: return@mapNotNull null
        InjectedItem(
            name = o.str("name"),
            type = o.str("type"),
            memberCount = memberCountOf(o.get("members")),
            includeAll = o.bool("include_all") || o.bool("include-all"),
        )
    }

/** 解析 effective；字段缺失（旧后端）全部默认空，不影响原文表单。 */
private fun parseEffective(root: JObj, rawCounts: Map<String, Int>): EffectiveData {
    val rawRules = rawCounts["rules"] ?: 0
    val eff = root.get("effective") as? JObj ?: return EffectiveData(
        injectedRulesRaw = rawRules,
        injectedRulesEffective = rawRules,
    )
    val countsObj = eff.get("counts") as? JObj
    val counts = SECTION_METAS.mapNotNull { meta ->
        jInt(countsObj?.get(meta.key))?.let { meta.key to it }
    }.toMap()
    val ov = eff.get("override") as? JObj
    val inj = eff.get("injected") as? JObj
    val injRules = inj?.get("rules") as? JObj
    val runtime = eff.get("runtime") as? JObj
    val nodes = jStrList(runtime?.get("nodes"))
    return EffectiveData(
        counts = counts,
        overridePresent = ov?.bool("present") ?: false,
        overrideEnabled = ov?.bool("enabled") ?: false,
        overrideKind = ov?.str("kind") ?: "",
        overrideName = ov?.str("name") ?: "",
        resourcesPresent = eff.bool("resources_present"),
        warnings = jStrList(eff.get("warnings")),
        injected = listOf(
            "proxies", "proxy-providers", "proxy-groups", "rule-providers", "listeners",
        ).associateWith { parseInjectedItems(inj?.get(it)) },
        injectedRulesRaw = jInt(injRules?.get("raw")) ?: rawRules,
        injectedRulesEffective = jInt(injRules?.get("effective"))
            ?: (counts["rules"] ?: rawRules),
        runtimePresent = runtime?.bool("present") ?: false,
        runtimeNodeCount = jInt(runtime?.get("node_count")) ?: nodes.size,
        runtimeNodes = nodes,
        runtimeGroups = ((runtime?.get("groups") as? JArr)?.items ?: emptyList())
            .mapNotNull { item ->
                val o = item as? JObj ?: return@mapNotNull null
                RuntimeGroup(o.str("name"), o.str("type"), memberCountOf(o.get("members")))
            },
    )
}

private fun sectionSummary(meta: SectionMeta, value: JVal?, count: Int): String {
    return when (meta.kind) {
        SectionKind.OBJ -> {
            if (value == null || value is JNull) {
                "未配置"
            } else {
                val obj = value as? JObj ?: return "—"
                when (meta.key) {
                    "global" -> listOf(
                        obj.str("mode").takeIf { it.isNotBlank() }?.let { "模式 $it" },
                        (obj.get("mixed-port") as? JNum)?.raw?.let { "mixed-port $it" },
                    ).filterNotNull().joinToString(" · ").ifBlank { "$count 个键" }
                    "dns" -> {
                        val ns = (obj.get("nameserver") as? JArr)?.items?.size ?: 0
                        (if (obj.bool("enable")) "已启用" else "未启用") +
                            (if (ns > 0) " · nameserver $ns 个" else "")
                    }
                    "sniffer" -> if (obj.bool("enable")) "已启用" else "未启用"
                    else -> "$count 个键"
                }
            }
        }
        SectionKind.LIST_OBJ -> {
            val names = ((value as? JArr)?.items ?: emptyList())
                .mapNotNull { (it as? JObj)?.str("name")?.takeIf { n -> n.isNotBlank() } }
            if (count == 0) "无条目"
            else "$count 个" + if (names.isNotEmpty()) {
                " · " + names.take(2).joinToString("、") +
                    if (names.size > 2) " 等" else ""
            } else ""
        }
        SectionKind.MAP_OBJ, SectionKind.MAP_RULES -> {
            val keys = (value as? JObj)?.keys() ?: emptyList()
            if (count == 0) "无条目"
            else "$count 个" + if (keys.isNotEmpty()) {
                " · " + keys.take(2).joinToString("、") +
                    if (keys.size > 2) " 等" else ""
            } else ""
        }
        SectionKind.RULES -> {
            val first = ((value as? JArr)?.items?.firstOrNull() as? JStr)?.value ?: ""
            if (count == 0) "无规则"
            else "$count 条" + if (first.isNotBlank()) " · 首条 $first" else ""
        }
    }
}

// ---------------------------------------------------------------- 编辑整页

/**
 * 订阅编辑整页：基本信息（PATCH 真保存）+ 配置表单十区列表 +
 * 编辑 YAML / 覆写 / Host 跳转行（标注作用域，不做假开关）。
 * 分区点进去是草稿编辑页，保存才 PUT 整区。
 */
@Composable
internal fun ProfileEditPage(
    profile: Profile,
    onBack: () -> Unit,
    onOpenYaml: (Profile) -> Unit,
    onOpenResources: (String, Boolean) -> Unit,
    onOpenHost: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var currentName by remember { mutableStateOf(profile.name) }
    var nameText by remember { mutableStateOf(profile.name) }
    var urlText by remember { mutableStateOf(profile.sourceUrl) }
    var uaText by remember { mutableStateOf(profile.userAgent) }
    var intervalText by remember {
        mutableStateOf(if (profile.updateIntervalMin > 0) profile.updateIntervalMin.toString() else "")
    }
    // 基本信息已保存基准（dirty 判断与 PATCH 只提交变化字段）
    var savedName by remember { mutableStateOf(profile.name) }
    var savedUrl by remember { mutableStateOf(profile.sourceUrl) }
    var savedUa by remember { mutableStateOf(profile.userAgent) }
    var savedInterval by remember { mutableIntStateOf(profile.updateIntervalMin) }
    var basicBusy by remember { mutableStateOf(false) }

    var structure by remember { mutableStateOf<StructureData?>(null) }
    var structureError by remember { mutableStateOf<String?>(null) }
    var structureBusy by remember { mutableStateOf(false) }
    var openSection by remember { mutableStateOf<SectionMeta?>(null) }
    // 保存/undo 后递增，强制分区页以新基准重建草稿
    var reloadEpoch by remember { mutableIntStateOf(0) }
    var undoBusy by remember { mutableStateOf(false) }
    var resultWarnings by remember { mutableStateOf<List<String>>(emptyList()) }
    var resultTitle by remember { mutableStateOf("") }

    suspend fun loadStructure() {
        structureBusy = true
        try {
            val text = Api.requestText(
                "GET", "/api/profiles/" + Api.enc(currentName) + "/structure",
                timeoutMs = 15_000,
            )
            structure = parseStructure(parseJVal(text) as JObj)
            structureError = null
        } catch (e: Exception) {
            if (structure == null) structureError = friendlyError(e)
            else showErrorToast(context, e)
        } finally {
            structureBusy = false
        }
    }

    LaunchedEffect(Unit) { loadStructure() }

    fun doUndo() {
        if (undoBusy) return
        undoBusy = true
        scope.launch {
            try {
                val text = Api.requestText(
                    "POST",
                    "/api/profiles/" + Api.enc(currentName) + "/structure/undo",
                    "{}", 30_000,
                )
                val out = parseJVal(text) as JObj
                val warnings = ((out.get("warnings") as? JArr)?.items
                    ?.mapNotNull { (it as? JStr)?.value } ?: emptyList())
                Toast.makeText(
                    context,
                    if (out.bool("restarted")) "已撤销并重启内核" else "已撤销上一次保存",
                    Toast.LENGTH_SHORT,
                ).show()
                if (warnings.isNotEmpty()) {
                    resultTitle = "撤销完成，有提示"
                    resultWarnings = warnings
                }
                reloadEpoch++
                loadStructure()
            } catch (e: Exception) {
                showErrorToast(context, e)
            } finally {
                undoBusy = false
            }
        }
    }

    fun saveBasic() {
        val name = nameText.trim()
        val url = urlText.trim()
        val ua = uaText.trim()
        val intervalRaw = intervalText.trim()
        if (name.isEmpty()) {
            Toast.makeText(context, "配置名称不能为空", Toast.LENGTH_SHORT).show()
            return
        }
        val interval = if (intervalRaw.isEmpty()) 0 else intervalRaw.toIntOrNull()
        if (interval == null || interval < 0) {
            Toast.makeText(context, "自动更新间隔填分钟数，0 或留空表示关闭", Toast.LENGTH_SHORT).show()
            return
        }
        if (interval in 1..14) {
            Toast.makeText(
                context, "自动更新间隔最小 15 分钟，填 0 关闭或填 15 以上", Toast.LENGTH_SHORT,
            ).show()
            return
        }
        val payload = JObj()
        if (name != savedName) payload.set("name", JStr(name))
        if (url != savedUrl) payload.set("source_url", JStr(url))
        if (ua != savedUa) payload.set("user_agent", JStr(ua))
        if (interval != savedInterval) payload.set("update_interval_min", JNum(interval.toString()))
        if (payload.entries.isEmpty()) {
            Toast.makeText(context, "基本信息没有改动", Toast.LENGTH_SHORT).show()
            return
        }
        basicBusy = true
        scope.launch {
            try {
                val text = Api.requestText(
                    "PATCH", "/api/profiles/" + Api.enc(currentName),
                    payload.toJson(), 30_000,
                )
                val out = parseJVal(text) as JObj
                val finalName = out.str("name").ifBlank { name }
                currentName = finalName
                savedName = finalName
                nameText = finalName
                savedUrl = url
                savedUa = out.str("user_agent")
                uaText = savedUa
                savedInterval = (out.get("update_interval_min") as? JNum)
                    ?.toLongOrNull()?.toInt() ?: interval
                intervalText = if (savedInterval > 0) savedInterval.toString() else ""
                Toast.makeText(
                    context,
                    if (out.bool("restarted")) "已保存并重启内核" else "基本信息已保存",
                    Toast.LENGTH_SHORT,
                ).show()
                if (finalName != profile.name) loadStructure()
            } catch (e: Exception) {
                val errs = (e as? Api.ApiException)?.errors ?: emptyList()
                if (errs.isNotEmpty()) {
                    resultTitle = "保存失败"
                    resultWarnings = errs
                } else {
                    showErrorToast(context, e)
                }
            } finally {
                basicBusy = false
            }
        }
    }

    if (resultWarnings.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { resultWarnings = emptyList() },
            title = { Text(resultTitle) },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    resultWarnings.forEach { w ->
                        Text("· $w", fontSize = 13.sp, color = TextMain)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { resultWarnings = emptyList() }) {
                    Text("知道了", color = TealDark)
                }
            },
        )
    }

    val section = openSection
    if (section != null) {
        val data = structure
        if (data == null) {
            openSection = null
        } else {
            key(section.key, reloadEpoch) {
                SectionEditPage(
                    profileName = currentName,
                    meta = section,
                    initial = data.sections.get(section.key)?.deepCopy() ?: JNull,
                    effective = data.effective,
                    note = data.notes[section.key] ?: "",
                    undoAvailable = data.undoAvailable,
                    undoBusy = undoBusy,
                    onUndo = { doUndo() },
                    onBack = { openSection = null },
                    onSaved = { warnings, restarted ->
                        Toast.makeText(
                            context,
                            if (restarted) "已保存并重启内核" else "已保存",
                            Toast.LENGTH_SHORT,
                        ).show()
                        if (warnings.isNotEmpty()) {
                            resultTitle = "保存成功，有提示"
                            resultWarnings = warnings
                        }
                        reloadEpoch++
                        scope.launch { loadStructure() }
                    },
                )
            }
            return
        }
    }

    BackHandler { onBack() }

    val basicDirty = nameText.trim() != savedName || urlText.trim() != savedUrl ||
        uaText.trim() != savedUa ||
        (intervalText.trim().toIntOrNull() ?: if (intervalText.trim().isEmpty()) 0 else -1) != savedInterval

    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 8.dp)) {
        EditorTopBar(
            title = "编辑订阅",
            subtitle = currentName + if (structure?.active == true) " · 使用中" else "",
            onBack = onBack,
        ) {
            Box(
                Modifier.size(38.dp).clip(RoundedCornerShape(50))
                    .background(SoftColor.copy(alpha = 0.55f))
                    .alpha(if (structureBusy) 0.5f else 1f)
                    .clickable(enabled = !structureBusy) {
                        reloadEpoch++
                        scope.launch { loadStructure() }
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (structureBusy) {
                    CircularProgressIndicator(color = Teal, modifier = Modifier.size(17.dp))
                } else {
                    LineIcon("refresh", TextMain, 18.dp)
                }
            }
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 本地修改层状态：present / warning / undo
            val data = structure
            if (data != null && (data.localEditsPresent || data.localEditsWarning.isNotBlank())) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (data.localEditsPresent) {
                        val titles = data.localEditsSections.map { k ->
                            SECTION_METAS.firstOrNull { it.key == k }?.title ?: k
                        }
                        NoticeBox(
                            listOf(
                                "有本地修改（${titles.joinToString("、")}），" +
                                    "更新订阅后会自动重放，不会被订阅原文覆盖",
                            ),
                            danger = false,
                        )
                    }
                    if (data.localEditsWarning.isNotBlank()) {
                        NoticeBox(listOf(data.localEditsWarning), danger = true)
                    }
                }
            }

            WhiteCard {
                Text("基本信息", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextMain)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = nameText, onValueChange = { nameText = it },
                    label = { Text("配置名称") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = urlText, onValueChange = { urlText = it },
                    label = { Text("订阅链接（URL，留空表示手动配置）") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = uaText, onValueChange = { uaText = it },
                    label = { Text("User-Agent（留空用默认）") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = intervalText,
                    onValueChange = { v -> intervalText = v.filter { it.isDigit() } },
                    label = { Text("自动更新间隔（分钟，0/留空关闭，最小 15）") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(50))
                        .background(
                            if (basicDirty && !basicBusy) Teal
                            else Teal.copy(alpha = 0.35f)
                        )
                        .clickable(enabled = basicDirty && !basicBusy) { saveBasic() }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (basicBusy) "保存中…" else "保存基本信息",
                        fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
                    )
                }
            }

            WhiteCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "配置表单", fontSize = 16.sp, fontWeight = FontWeight.Bold,
                        color = TextMain, modifier = Modifier.weight(1f),
                    )
                    if (structure?.undoAvailable == true) {
                        Row(
                            Modifier.clip(RoundedCornerShape(50))
                                .background(SoftColor.copy(alpha = 0.55f))
                                .clickable(enabled = !undoBusy) { doUndo() }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FormIcon("undo", TealDark, 15.dp)
                            Spacer(Modifier.width(5.dp))
                            Text(
                                if (undoBusy) "撤销中…" else "撤销上次保存",
                                fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TealDark,
                            )
                        }
                    }
                }
                val eff = structure?.effective
                if (eff != null && eff.showOverrideNotice) {
                    // 有覆写/resources 注入：说明生效配置与原文的区别，
                    // 注入项只读、去覆写里改；跳转复用下方 jumpRow 的回调。
                    val who = when {
                        eff.overrideName.isNotBlank() && eff.overrideKind.isNotBlank() ->
                            "${eff.overrideName}·${eff.overrideKind}"
                        eff.overrideName.isNotBlank() -> eff.overrideName
                        eff.overrideKind.isNotBlank() -> "覆写·${eff.overrideKind}"
                        eff.resourcesPresent && !eff.overridePresent -> "配置资源"
                        else -> "覆写"
                    }
                    Spacer(Modifier.height(8.dp))
                    NoticeBox(
                        listOf(
                            "当前生效配置含覆写注入（$who）：表单编辑的是订阅原文，" +
                                "注入的节点/集合/组只读显示，去覆写里改",
                        ) + eff.warnings,
                        danger = false,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier.clip(RoundedCornerShape(50))
                            .background(SoftColor.copy(alpha = 0.55f))
                            .clickable { onOpenResources(currentName, true) }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LineIcon("resource", TealDark, 16.dp)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "去覆写与扩展", fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold, color = TealDark,
                        )
                        Spacer(Modifier.width(4.dp))
                        LineIcon("chev", TextSub, 14.dp)
                    }
                    Spacer(Modifier.height(4.dp))
                } else {
                    Text(
                        "按区可视化编辑订阅原文，改动先落草稿，进分区页点保存才写回；" +
                            "本地改动会在更新订阅后自动重放。",
                        fontSize = 12.sp, color = TextSub,
                        modifier = Modifier.padding(top = 6.dp, bottom = 4.dp),
                    )
                }
                when {
                    structure == null && structureError != null -> Column {
                        Text(
                            "配置表单加载失败：$structureError",
                            fontSize = 13.sp, color = Color(0xFFC62828),
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        TextButton(
                            enabled = !structureBusy,
                            onClick = { scope.launch { loadStructure() } },
                        ) {
                            Text(
                                if (structureBusy) "重试中…" else "重试",
                                color = TealDark, fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    structure == null -> Row(
                        Modifier.padding(vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(color = Teal, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("正在读取配置…", color = TextSub, fontSize = 13.sp)
                    }
                    else -> SECTION_METAS.forEachIndexed { idx, meta ->
                        if (idx > 0) {
                            Box(
                                Modifier.fillMaxWidth().height(1.dp)
                                    .background(BorderColor.copy(alpha = 0.5f))
                            )
                        }
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable { openSection = meta }
                                .padding(vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    meta.title, fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold, color = TextMain,
                                )
                                val injN = structure!!.effective.injectedCount(meta.key)
                                Text(
                                    sectionSummary(
                                        meta,
                                        structure!!.sections.get(meta.key),
                                        structure!!.counts[meta.key] ?: 0,
                                    ) + if (injN != 0) " · 覆写注入$injN" else "",
                                    fontSize = 12.sp, color = TextSub,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                            val count = structure!!.counts[meta.key] ?: 0
                            val effCount = structure!!.effective.counts[meta.key] ?: count
                            Box(
                                Modifier.clip(RoundedCornerShape(50))
                                    .background(SoftColor)
                                    .padding(horizontal = 10.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    if (effCount != count) "原文$count·生效$effCount"
                                    else "$count",
                                    fontSize = 12.sp, color = TealDark,
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            LineIcon("chev", TextSub, 16.dp)
                        }
                    }
                }
            }

            WhiteCard {
                @Composable
                fun jumpRow(
                    icon: String,
                    title: String,
                    scopeDesc: String,
                    act: () -> Unit,
                ) {
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable { act() }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LineIcon(icon, TealDark, 19.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                title, fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold, color = TextMain,
                            )
                            Text(scopeDesc, fontSize = 12.sp, color = TextSub)
                        }
                        LineIcon("chev", TextSub, 16.dp)
                    }
                }
                jumpRow("code", "编辑 YAML", "作用域：本订阅原文全文") {
                    onOpenYaml(profile.copy(name = currentName, sourceUrl = savedUrl))
                }
                Box(
                    Modifier.fillMaxWidth().height(1.dp)
                        .background(BorderColor.copy(alpha = 0.5f))
                )
                jumpRow("resource", "覆写与扩展", "作用域：本配置的配置资源") {
                    onOpenResources(currentName, true)
                }
                Box(
                    Modifier.fillMaxWidth().height(1.dp)
                        .background(BorderColor.copy(alpha = 0.5f))
                )
                jumpRow("globe", "自定义 Host", "作用域：全局，写入所有订阅原文") {
                    onOpenHost()
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

// ---------------------------------------------------------------- 分区草稿页

/**
 * 单分区草稿编辑：改动只落本地草稿（可变 JVal + tick 触发重组），
 * 顶栏保存才 PUT 整区提交。校验失败 errors 逐条展示、草稿保留；
 * 成功回调父级刷新 structure 并以新基准重建本页。
 */
@Composable
private fun SectionEditPage(
    profileName: String,
    meta: SectionMeta,
    initial: JVal,
    effective: EffectiveData,
    note: String,
    undoAvailable: Boolean,
    undoBusy: Boolean,
    onUndo: () -> Unit,
    onBack: () -> Unit,
    onSaved: (warnings: List<String>, restarted: Boolean) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var draft by remember { mutableStateOf(initial.deepCopy()) }
    val originalJson = remember { initial.toJson() }
    var tick by remember { mutableIntStateOf(0) }
    val bump: () -> Unit = { tick++ }
    val dirty = remember(tick, draft) { draft.toJson() != originalJson }
    // 条目改名登记（旧名 -> 新名），保存时随 renames 提交，
    // 后端据此同步代理组引用/规则目标。
    val renames = remember { mutableMapOf<String, String>() }
    var saveBusy by remember { mutableStateOf(false) }
    var saveErrors by remember { mutableStateOf<List<String>>(emptyList()) }
    var confirmLeave by remember { mutableStateOf(false) }
    var confirmUndo by remember { mutableStateOf(false) }
    var confirmDeleteSection by remember { mutableStateOf(false) }
    // 条目子页：LIST_OBJ 用索引，MAP_* 用键名
    var openEntryIndex by remember { mutableStateOf<Int?>(null) }
    var openEntryKey by remember { mutableStateOf<String?>(null) }
    // 覆写注入/运行时只读区（列表下方，不进草稿）：proxies 恒显示
    // （含内核未运行提示），其余区有注入（或运行时组）才显示。
    val readOnlyFooter: (@Composable (String) -> Unit)? =
        if (meta.key == "proxies" ||
            effective.injected[meta.key]?.isNotEmpty() == true ||
            (meta.key == "proxy-groups" && effective.runtimePresent &&
                effective.runtimeGroups.isNotEmpty())
        ) {
            { q -> ReadOnlyEffectiveFooter(meta, effective, q) }
        } else null

    fun tryBack() {
        if (openEntryIndex != null || openEntryKey != null) {
            openEntryIndex = null
            openEntryKey = null
        } else if (dirty) {
            confirmLeave = true
        } else {
            onBack()
        }
    }
    BackHandler { tryBack() }

    fun save() {
        if (saveBusy || !dirty) return
        saveBusy = true
        saveErrors = emptyList()
        scope.launch {
            try {
                val sections = JObj()
                sections.set(meta.key, draft.deepCopy())
                val body = JObj()
                body.set("sections", sections)
                if (renames.isNotEmpty()) {
                    val r = JObj()
                    renames.forEach { (old, new) -> r.set(old, JStr(new)) }
                    body.set("renames", r)
                }
                val text = Api.requestText(
                    "PUT",
                    "/api/profiles/" + Api.enc(profileName) + "/structure",
                    body.toJson(), 60_000,
                )
                val out = parseJVal(text) as JObj
                val warnings = ((out.get("warnings") as? JArr)?.items
                    ?.mapNotNull { (it as? JStr)?.value } ?: emptyList())
                onSaved(warnings, out.bool("restarted"))
            } catch (e: Exception) {
                val errs = (e as? Api.ApiException)?.errors ?: emptyList()
                saveErrors = if (errs.isNotEmpty()) errs
                else listOf(friendlyError(e).ifBlank { "保存失败" })
            } finally {
                saveBusy = false
            }
        }
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text("放弃未保存的修改？") },
            text = {
                Text(
                    "「${meta.title}」区有未保存的草稿改动，返回将丢弃。",
                    color = TextSub,
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmLeave = false; onBack() }) {
                    Text("放弃修改", color = Color(0xFFC62828))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmLeave = false }) {
                    Text("继续编辑", color = TealDark)
                }
            },
        )
    }
    if (confirmUndo) {
        AlertDialog(
            onDismissRequest = { confirmUndo = false },
            title = { Text("撤销上次保存？") },
            text = {
                Text(
                    "当前「${meta.title}」草稿有未保存改动，撤销将丢弃草稿，" +
                        "并把原文恢复到上一次表单保存之前。",
                    color = TextSub,
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmUndo = false; onUndo() }) {
                    Text("撤销并丢弃草稿", color = Color(0xFFC62828))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmUndo = false }) {
                    Text("取消", color = TealDark)
                }
            },
        )
    }
    if (confirmDeleteSection) {
        AlertDialog(
            onDismissRequest = { confirmDeleteSection = false },
            title = { Text("删除「${meta.title}」整区？") },
            text = {
                Text(
                    if (meta.key == "global") {
                        "保存后将删除原文全部顶层标量键（mode、端口等），" +
                            "tun/profile 等非标量键不受影响。"
                    } else {
                        "保存后将从订阅原文删除 ${meta.key} 整区。"
                    },
                    color = TextSub,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDeleteSection = false
                    draft = JNull
                    bump()
                }) { Text("删除整区", color = Color(0xFFC62828)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteSection = false }) {
                    Text("取消", color = TextSub)
                }
            },
        )
    }

    // 条目字段子页
    val entryIndex = openEntryIndex
    val entryKey = openEntryKey
    if (entryIndex != null || entryKey != null) {
        val entryObj: JObj? = when {
            entryIndex != null -> (draft as? JArr)?.items?.getOrNull(entryIndex) as? JObj
            entryKey != null -> (draft as? JObj)?.get(entryKey) as? JObj
            else -> null
        }
        if (entryObj == null) {
            openEntryIndex = null
            openEntryKey = null
        } else {
            val entryTitle = entryKey ?: entryObj.str("name").ifBlank { "条目 ${entryIndex!! + 1}" }
            Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 8.dp)) {
                EditorTopBar(
                    title = entryTitle,
                    subtitle = "${meta.title} · 草稿${if (dirty) "（未保存）" else ""}",
                    onBack = { openEntryIndex = null; openEntryKey = null },
                ) {
                    SaveButton(dirty = dirty, busy = saveBusy) { save() }
                }
                if (saveErrors.isNotEmpty()) {
                    NoticeBox(saveErrors, danger = true)
                    Spacer(Modifier.height(10.dp))
                }
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    WhiteCard {
                        // MAP 区条目名就是键名，改名走键改名 + renames 登记
                        if (entryKey != null) {
                            var keyText by remember(entryKey) { mutableStateOf(entryKey) }
                            Text(
                                "条目名称（键名）", fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold, color = TextMain,
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = keyText, onValueChange = { keyText = it },
                                    singleLine = true, modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(8.dp))
                                TextButton(
                                    enabled = keyText.trim().isNotBlank() &&
                                        keyText.trim() != entryKey,
                                    onClick = {
                                        val newKey = keyText.trim()
                                        val parent = draft as? JObj
                                        if (parent == null) return@TextButton
                                        if (parent.has(newKey)) {
                                            Toast.makeText(
                                                context, "已存在同名条目「$newKey」",
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                            return@TextButton
                                        }
                                        parent.renameKey(entryKey, newKey)
                                        recordRename(renames, entryKey, newKey)
                                        openEntryKey = newKey
                                        bump()
                                    },
                                ) { Text("改名", color = TealDark, fontWeight = FontWeight.SemiBold) }
                            }
                            Spacer(Modifier.height(14.dp))
                        }
                        ObjFields(
                            obj = entryObj,
                            tick = tick,
                            bump = bump,
                            commonKeys = meta.commonKeys,
                            depth = 0,
                            onNameRenamed = { old, new -> recordRename(renames, old, new) },
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
            return
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 8.dp)) {
        EditorTopBar(
            title = meta.title,
            subtitle = "$profileName · ${meta.key}" +
                if (dirty) " · 草稿未保存" else "",
            onBack = { tryBack() },
        ) {
            if (undoAvailable) {
                Box(
                    Modifier.size(38.dp).clip(RoundedCornerShape(50))
                        .background(SoftColor.copy(alpha = 0.55f))
                        .alpha(if (undoBusy) 0.4f else 1f)
                        .clickable(enabled = !undoBusy) {
                            if (dirty) confirmUndo = true else onUndo()
                        },
                    contentAlignment = Alignment.Center,
                ) { FormIcon("undo", TextMain, 18.dp) }
                Spacer(Modifier.width(8.dp))
            }
            SaveButton(dirty = dirty, busy = saveBusy) { save() }
        }
        if (note.isNotBlank()) {
            Text(
                note, fontSize = 12.sp, color = TextSub,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )
        }
        if (saveErrors.isNotEmpty()) {
            NoticeBox(saveErrors, danger = true)
            Spacer(Modifier.height(10.dp))
        }

        val d = draft
        when {
            // 未配置（dns/sniffer 为 null）或已标记删区
            d is JNull -> {
                val wasNull = initial is JNull
                // 原文没这区也可能有覆写注入/运行时节点，只读区照样显示
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                WhiteCard {
                    Text(
                        if (wasNull) "「${meta.title}」未配置" else "已标记删除整区",
                        fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextMain,
                    )
                    Text(
                        if (wasNull) {
                            "订阅原文里没有 ${meta.key} 区。添加后在草稿里编辑，保存才写回。"
                        } else {
                            "点顶栏保存后，${meta.key} 整区将从订阅原文删除；" +
                                "也可以恢复草稿继续编辑。"
                        },
                        fontSize = 13.sp, color = TextSub,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            Modifier.clip(RoundedCornerShape(50)).background(Teal)
                                .clickable {
                                    draft = when (meta.kind) {
                                        SectionKind.OBJ, SectionKind.MAP_OBJ,
                                        SectionKind.MAP_RULES -> JObj()
                                        SectionKind.LIST_OBJ, SectionKind.RULES -> JArr()
                                    }
                                    bump()
                                }
                                .padding(horizontal = 18.dp, vertical = 10.dp)
                        ) {
                            Text(
                                if (wasNull) "添加${meta.title}" else "恢复为空区",
                                fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                            )
                        }
                        if (!wasNull) {
                            Box(
                                Modifier.clip(RoundedCornerShape(50))
                                    .background(SoftColor)
                                    .clickable {
                                        draft = initial.deepCopy()
                                        renames.clear()
                                        bump()
                                    }
                                    .padding(horizontal = 18.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    "恢复原草稿", fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold, color = TealDark,
                                )
                            }
                        }
                    }
                }
                readOnlyFooter?.invoke("")
                Spacer(Modifier.height(8.dp))
                }
            }
            meta.kind == SectionKind.OBJ && d is JObj -> {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    WhiteCard {
                        ObjFields(
                            obj = d, tick = tick, bump = bump,
                            commonKeys = meta.commonKeys, depth = 0,
                            onNameRenamed = null,
                        )
                    }
                    DeleteSectionRow(meta.title) { confirmDeleteSection = true }
                    Spacer(Modifier.height(8.dp))
                }
            }
            meta.kind == SectionKind.RULES && d is JArr -> {
                RulesEditor(
                    arr = d, tick = tick, bump = bump,
                    modifier = Modifier.weight(1f),
                )
                DeleteSectionRow(meta.title) { confirmDeleteSection = true }
            }
            meta.kind == SectionKind.LIST_OBJ && d is JArr -> {
                EntryListEditor(
                    meta = meta, arr = d, tick = tick, bump = bump,
                    onOpenEntry = { openEntryIndex = it },
                    footer = readOnlyFooter,
                    modifier = Modifier.weight(1f),
                )
                DeleteSectionRow(meta.title) { confirmDeleteSection = true }
            }
            (meta.kind == SectionKind.MAP_OBJ || meta.kind == SectionKind.MAP_RULES) && d is JObj -> {
                MapEntryListEditor(
                    meta = meta, obj = d, tick = tick, bump = bump,
                    onOpenEntry = { openEntryKey = it },
                    footer = readOnlyFooter,
                    modifier = Modifier.weight(1f),
                )
                DeleteSectionRow(meta.title) { confirmDeleteSection = true }
            }
            else -> WhiteCard {
                Text(
                    "「${meta.title}」区数据形态异常（${d.javaClass.simpleName}），" +
                        "请用编辑 YAML 查看原文。",
                    color = TextSub, fontSize = 13.sp,
                )
            }
        }
    }
}

@Composable
private fun SaveButton(dirty: Boolean, busy: Boolean, onSave: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(50))
            .background(if (dirty && !busy) Teal else Teal.copy(alpha = 0.35f))
            .clickable(enabled = dirty && !busy) { onSave() }
            .padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            if (busy) "保存中…" else "保存",
            fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
        )
    }
}

@Composable
private fun DeleteSectionRow(title: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 10.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFFC62828).copy(alpha = 0.08f))
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LineIcon("trash", Color(0xFFC62828), 18.dp)
        Spacer(Modifier.width(10.dp))
        Text(
            "删除「$title」整区（保存后生效）",
            fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFC62828),
        )
    }
}

/** 改名登记：链式合并 A->B->C 只留 A->C；改回原名则撤销登记。 */
private fun recordRename(renames: MutableMap<String, String>, old: String, new: String) {
    if (old.isBlank() || new.isBlank() || old == new) return
    val origin = renames.entries.firstOrNull { it.value == old }?.key
    if (origin != null) {
        if (origin == new) renames.remove(origin) else renames[origin] = new
    } else {
        renames[old] = new
    }
}

// ---------------------------------------------------------------- 通用字段表单

/** 常用字段缺失时快捷添加的默认值推断（只决定初始值，之后可改可删）。 */
private fun defaultValueForKey(key: String): JVal = when (key) {
    "enable", "lazy", "udp", "tls", "ipv6", "allow-lan", "unified-delay",
    "tcp-concurrent", "use-hosts", "use-system-hosts", "respect-rules",
    "force-dns-mapping", "parse-pure-ip", "override-destination",
    "skip-cert-verify", "disable-keep-alive" -> JBool(key == "enable")
    "mixed-port", "port", "socks-port", "redir-port", "tproxy-port" -> JNum("0")
    "interval", "tolerance", "keep-alive-interval", "keep-alive-idle" -> JNum("0")
    "proxies", "use", "nameserver", "fallback", "default-nameserver",
    "proxy-server-nameserver", "direct-nameserver", "fake-ip-filter",
    "force-domain", "skip-domain" -> JArr()
    "health-check", "sniff", "nameserver-policy" -> JObj()
    else -> JStr("")
}

/**
 * 对象字段表单：常用字段排前加粗，其余保持原文顺序；每字段按值
 * 类型给真控件（开关/数字/文本/列表/嵌套对象），可删键、可新增键。
 * 显示顺序不改草稿本身的键序。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ObjFields(
    obj: JObj,
    tick: Int,
    bump: () -> Unit,
    commonKeys: List<String>,
    depth: Int,
    onNameRenamed: ((String, String) -> Unit)?,
) {
    // tick 变化即重读草稿（草稿是可变结构，靠 tick 触发重组）
    @Suppress("UNUSED_EXPRESSION") tick
    val context = LocalContext.current
    val orderedKeys = remember(tick, obj) {
        val present = obj.keys()
        commonKeys.filter { it in present } + present.filter { it !in commonKeys }
    }
    var newKeyText by remember(obj) { mutableStateOf("") }
    var newKeyType by remember(obj) { mutableStateOf("文本") }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (orderedKeys.isEmpty()) {
            Text("暂无字段，用下方添加。", fontSize = 13.sp, color = TextSub)
        }
        orderedKeys.forEach { keyName ->
            val value = obj.get(keyName) ?: return@forEach
            key(keyName) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            keyName,
                            fontSize = 13.sp,
                            fontWeight = if (keyName in commonKeys) {
                                FontWeight.Bold
                            } else {
                                FontWeight.SemiBold
                            },
                            color = TextMain,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.weight(1f),
                        )
                        if (value is JBool) {
                            WebSwitch(checked = value.value) {
                                value.value = it
                                bump()
                            }
                        }
                        Spacer(Modifier.width(6.dp))
                        Box(
                            Modifier.size(30.dp).clip(RoundedCornerShape(50))
                                .clickable {
                                    obj.remove(keyName)
                                    bump()
                                },
                            contentAlignment = Alignment.Center,
                        ) { FormIcon("x", TextSub, 15.dp) }
                    }
                    if (value !is JBool) {
                        Spacer(Modifier.height(5.dp))
                        ValueEditor(
                            value = value,
                            tick = tick,
                            bump = bump,
                            depth = depth,
                            onTextChanged = if (keyName == "name" && onNameRenamed != null) {
                                { old, new -> onNameRenamed(old, new) }
                            } else null,
                            onReplace = { newVal ->
                                val oldName = if (keyName == "name") {
                                    (value as? JStr)?.value ?: ""
                                } else ""
                                obj.set(keyName, newVal)
                                if (keyName == "name" && onNameRenamed != null) {
                                    val newName = (newVal as? JStr)?.value ?: ""
                                    if (oldName.isNotBlank() && newName.isNotBlank() &&
                                        oldName != newName
                                    ) {
                                        onNameRenamed(oldName, newName)
                                    }
                                }
                                bump()
                            },
                        )
                    }
                }
            }
        }

        // 常用但缺失的字段：快捷添加（真写入草稿）
        val missingCommon = commonKeys.filter { !obj.has(it) }
        if (depth == 0 && missingCommon.isNotEmpty()) {
            Column {
                Text("添加常用字段", fontSize = 12.sp, color = TextSub)
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    missingCommon.forEach { k ->
                        Box(
                            Modifier.clip(RoundedCornerShape(50))
                                .background(SoftColor.copy(alpha = 0.6f))
                                .clickable {
                                    obj.set(k, defaultValueForKey(k))
                                    bump()
                                }
                                .padding(horizontal = 11.dp, vertical = 6.dp)
                        ) {
                            Text(
                                "+ $k", fontSize = 12.sp, color = TealDark,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }
                }
            }
        }

        // 新增任意键
        Column {
            Text("新增字段", fontSize = 12.sp, color = TextSub)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newKeyText, onValueChange = { newKeyText = it },
                    placeholder = { Text("键名") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                TextButton(
                    enabled = newKeyText.trim().isNotBlank(),
                    onClick = {
                        val k = newKeyText.trim()
                        if (obj.has(k)) {
                            Toast.makeText(context, "字段「$k」已存在", Toast.LENGTH_SHORT).show()
                            return@TextButton
                        }
                        obj.set(
                            k, when (newKeyType) {
                                "数字" -> JNum("0")
                                "开关" -> JBool(false)
                                "字符串列表" -> JArr()
                                "对象" -> JObj()
                                else -> JStr("")
                            }
                        )
                        newKeyText = ""
                        bump()
                    },
                ) { Text("添加", color = TealDark, fontWeight = FontWeight.SemiBold) }
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                listOf("文本", "数字", "开关", "字符串列表", "对象").forEach { t ->
                    val on = t == newKeyType
                    Box(
                        Modifier.clip(RoundedCornerShape(50))
                            .background(if (on) SoftColor else BorderColor.copy(alpha = 0.35f))
                            .clickable { newKeyType = t }
                            .padding(horizontal = 11.dp, vertical = 6.dp)
                    ) {
                        Text(
                            t, fontSize = 12.sp,
                            color = if (on) TealDark else TextSub,
                            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                }
            }
        }
    }
}

/** 单个值的控件，按类型分发；[onReplace] 用于类型变化（null 改文本等）。 */
@Composable
private fun ValueEditor(
    value: JVal,
    tick: Int,
    bump: () -> Unit,
    depth: Int,
    onReplace: (JVal) -> Unit,
    onTextChanged: ((old: String, new: String) -> Unit)? = null,
) {
    when (value) {
        is JStr -> {
            // 本地文本状态以值对象为 key；每次输入真写草稿
            var text by remember(value) { mutableStateOf(value.value) }
            OutlinedTextField(
                value = text,
                onValueChange = {
                    val oldText = value.value
                    text = it
                    value.value = it
                    if (oldText != it) onTextChanged?.invoke(oldText, it)
                    bump()
                },
                singleLine = !text.contains('\n'),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        is JNum -> {
            var text by remember(value) { mutableStateOf(value.raw) }
            val valid = text.isNotBlank() &&
                (text.toLongOrNull() != null || text.toDoubleOrNull() != null)
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        if (it.toLongOrNull() != null || it.toDoubleOrNull() != null) {
                            value.raw = it
                            bump()
                        }
                    },
                    singleLine = true,
                    isError = !valid,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (value.isInt) KeyboardType.Number
                        else KeyboardType.Decimal,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!valid) {
                    Text(
                        "不是有效数字，未写入草稿（原值 ${value.raw}）",
                        fontSize = 12.sp, color = Color(0xFFC62828),
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
        is JBool -> WebSwitch(checked = value.value) {
            value.value = it
            bump()
        }
        JNull -> Row(verticalAlignment = Alignment.CenterVertically) {
            Text("null", fontSize = 13.sp, color = TextSub, fontFamily = FontFamily.Monospace)
            Spacer(Modifier.width(10.dp))
            TextButton(onClick = { onReplace(JStr("")) }) {
                Text("改为文本", color = TealDark, fontSize = 13.sp)
            }
            TextButton(onClick = { onReplace(JObj()) }) {
                Text("改为对象", color = TealDark, fontSize = 13.sp)
            }
        }
        is JArr -> {
            val allStrings = value.items.all { it is JStr }
            if (allStrings) {
                StringListEditor(arr = value, tick = tick, bump = bump)
            } else {
                GenericListEditor(arr = value, tick = tick, bump = bump, depth = depth)
            }
        }
        is JObj -> Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(SoftColor.copy(alpha = 0.35f))
                .padding(12.dp)
        ) {
            ObjFields(
                obj = value, tick = tick, bump = bump,
                commonKeys = emptyList(), depth = depth + 1,
                onNameRenamed = null,
            )
        }
    }
}

/**
 * 字符串列表编辑（nameserver、代理组的 proxies 等）。条目多时
 * （组内节点可达数百）用搜索过滤 + 渲染上限，增删改都落草稿原索引。
 */
@Composable
private fun StringListEditor(arr: JArr, tick: Int, bump: () -> Unit) {
    @Suppress("UNUSED_EXPRESSION") tick
    var query by remember(arr) { mutableStateOf("") }
    var newItem by remember(arr) { mutableStateOf("") }
    val context = LocalContext.current
    val indexed = arr.items.mapIndexed { i, v -> i to ((v as? JStr)?.value ?: "") }
    val filtered = if (query.isBlank()) indexed
    else indexed.filter { it.second.contains(query.trim(), ignoreCase = true) }
    val shown = filtered.take(100)

    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        if (arr.items.size > 12) {
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                placeholder = { Text("搜索 ${arr.items.size} 条…") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        shown.forEach { (index, _) ->
            val item = arr.items.getOrNull(index) as? JStr ?: return@forEach
            key(index, item) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    var text by remember(item) { mutableStateOf(item.value) }
                    OutlinedTextField(
                        value = text,
                        onValueChange = {
                            text = it
                            item.value = it
                            bump()
                        },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(4.dp))
                    Box(
                        Modifier.size(32.dp).clip(RoundedCornerShape(50))
                            .clickable {
                                arr.items.removeAt(index)
                                bump()
                            },
                        contentAlignment = Alignment.Center,
                    ) { FormIcon("x", TextSub, 15.dp) }
                }
            }
        }
        if (filtered.size > shown.size) {
            Text(
                "还有 ${filtered.size - shown.size} 条未显示，搜索可定位编辑",
                fontSize = 12.sp, color = TextSub,
            )
        }
        if (arr.items.isEmpty()) {
            Text("空列表", fontSize = 12.sp, color = TextSub)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = newItem, onValueChange = { newItem = it },
                placeholder = { Text("新增一条") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            TextButton(
                enabled = newItem.trim().isNotBlank(),
                onClick = {
                    val v = newItem.trim()
                    if (arr.items.any { (it as? JStr)?.value == v }) {
                        Toast.makeText(context, "已存在「$v」", Toast.LENGTH_SHORT).show()
                        return@TextButton
                    }
                    arr.items.add(JStr(v))
                    newItem = ""
                    bump()
                },
            ) { Text("添加", color = TealDark, fontWeight = FontWeight.SemiBold) }
        }
    }
}

/** 非字符串列表（对象/混合）：逐项递归编辑，可增删。 */
@Composable
private fun GenericListEditor(arr: JArr, tick: Int, bump: () -> Unit, depth: Int) {
    @Suppress("UNUSED_EXPRESSION") tick
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        if (arr.items.isEmpty()) {
            Text("空列表", fontSize = 12.sp, color = TextSub)
        }
        arr.items.forEachIndexed { index, item ->
            key(index, item) {
                Row(verticalAlignment = Alignment.Top) {
                    Box(Modifier.weight(1f)) {
                        ValueEditor(
                            value = item, tick = tick, bump = bump, depth = depth,
                            onReplace = { newVal ->
                                arr.items[index] = newVal
                                bump()
                            },
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Box(
                        Modifier.size(32.dp).clip(RoundedCornerShape(50))
                            .clickable {
                                arr.items.removeAt(index)
                                bump()
                            },
                        contentAlignment = Alignment.Center,
                    ) { FormIcon("x", TextSub, 15.dp) }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { arr.items.add(JObj()); bump() }) {
                Text("+ 对象", color = TealDark, fontSize = 13.sp)
            }
            TextButton(onClick = { arr.items.add(JStr("")); bump() }) {
                Text("+ 文本", color = TealDark, fontSize = 13.sp)
            }
        }
    }
}

// ---------------------------------------------------------------- 条目列表

private fun entrySummary(meta: SectionMeta, obj: JObj): String {
    val type = obj.str("type")
    val parts = mutableListOf<String>()
    if (type.isNotBlank()) parts.add(type)
    when (meta.key) {
        "proxies" -> {
            val server = obj.str("server")
            val port = (obj.get("port") as? JNum)?.raw ?: ""
            if (server.isNotBlank()) {
                parts.add(server + if (port.isNotBlank()) ":$port" else "")
            }
        }
        "listeners" -> {
            val listen = obj.str("listen")
            val port = (obj.get("port") as? JNum)?.raw ?: ""
            val addr = listOf(listen, port).filter { it.isNotBlank() }.joinToString(":")
            if (addr.isNotBlank()) parts.add(addr)
            val proxy = obj.str("proxy")
            if (proxy.isNotBlank()) parts.add("→ $proxy")
        }
        "proxy-groups" -> {
            val n = (obj.get("proxies") as? JArr)?.items?.size ?: 0
            val use = (obj.get("use") as? JArr)?.items?.size ?: 0
            if (n > 0) parts.add("$n 个节点")
            if (use > 0) parts.add("use $use 个集合")
        }
        "proxy-providers", "rule-providers" -> {
            val url = obj.str("url")
            if (url.isNotBlank()) parts.add(url)
            val behavior = obj.str("behavior")
            if (behavior.isNotBlank()) parts.add(behavior)
        }
    }
    return parts.joinToString(" · ")
}

@Composable
private fun EntryRowActions(
    canUp: Boolean,
    canDown: Boolean,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onDelete: () -> Unit,
) {
    @Composable
    fun actBtn(icon: String, enabled: Boolean, tint: Color, act: () -> Unit) {
        Box(
            Modifier.size(34.dp).clip(RoundedCornerShape(50))
                .background(SoftColor.copy(alpha = 0.45f))
                .alpha(if (enabled) 1f else 0.3f)
                .clickable(enabled = enabled) { act() },
            contentAlignment = Alignment.Center,
        ) {
            if (icon == "trash") LineIcon("trash", tint, 16.dp)
            else FormIcon(icon, tint, 16.dp)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        actBtn("up", canUp, TextMain, onUp)
        actBtn("down", canDown, TextMain, onDown)
        actBtn("trash", true, Color(0xFFC62828), onDelete)
    }
}

/**
 * 分区页列表下方的只读区：覆写注入条目 + proxies 运行时节点
 * （proxy-groups 运行时组）。只展示、不进草稿，改动去覆写里做；
 * query 是分区页搜索框的当前值，注入/运行时列表跟着过滤。
 */
@Composable
private fun ReadOnlyEffectiveFooter(
    meta: SectionMeta,
    effective: EffectiveData,
    query: String,
) {
    val q = query.trim()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val injected = effective.injected[meta.key] ?: emptyList()
        if (injected.isNotEmpty()) {
            val shown = if (q.isBlank()) injected else injected.filter {
                it.name.contains(q, ignoreCase = true) ||
                    it.type.contains(q, ignoreCase = true)
            }
            WhiteCard(contentPadding = 14.dp) {
                Text(
                    "覆写注入（只读）", fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold, color = TextMain,
                )
                Text(
                    "共 ${injected.size} 个，由覆写注入、表单里改不了，" +
                        "去「覆写与扩展」里修改。",
                    fontSize = 12.sp, color = TextSub,
                    modifier = Modifier.padding(top = 2.dp),
                )
                Spacer(Modifier.height(8.dp))
                if (shown.isEmpty()) {
                    Text("没有匹配「$q」的注入条目。", fontSize = 13.sp, color = TextSub)
                } else {
                    Column(
                        Modifier.fillMaxWidth().heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        shown.forEach { item ->
                            Column {
                                Text(
                                    item.name.ifBlank { "（无名称）" },
                                    fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                                    color = TextMain, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val sub = listOfNotNull(
                                    item.type.takeIf { it.isNotBlank() },
                                    if (item.memberCount >= 0) {
                                        "成员 ${item.memberCount} 个"
                                    } else null,
                                    if (item.includeAll) "include-all 展开" else null,
                                ).joinToString(" · ")
                                if (sub.isNotBlank()) {
                                    Text(sub, fontSize = 12.sp, color = TextSub)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (meta.key == "proxies") {
            WhiteCard(contentPadding = 14.dp) {
                if (!effective.runtimePresent) {
                    Text(
                        "运行时节点（只读）", fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold, color = TextMain,
                    )
                    Text(
                        "内核未运行/暂无运行时数据，启动后显示实际节点。",
                        fontSize = 12.sp, color = TextSub,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                } else {
                    val nodes = effective.runtimeNodes
                    val shown = if (q.isBlank()) nodes
                    else nodes.filter { it.contains(q, ignoreCase = true) }
                    Text(
                        "运行时节点（只读，共 ${effective.runtimeNodeCount}）",
                        fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                        color = TextMain,
                    )
                    Text(
                        buildString {
                            append("内核当前实际节点（含覆写注入与集合展开），只读。")
                            if (q.isNotBlank()) append("搜索匹配 ${shown.size} 个。")
                            if (effective.runtimeNodeCount > nodes.size) {
                                append("仅显示前 ${nodes.size} 个。")
                            }
                        },
                        fontSize = 12.sp, color = TextSub,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    if (shown.isEmpty()) {
                        Text(
                            if (nodes.isEmpty()) "运行时暂无节点。"
                            else "没有匹配「$q」的运行时节点。",
                            fontSize = 13.sp, color = TextSub,
                        )
                    } else {
                        Column(
                            Modifier.fillMaxWidth().heightIn(max = 320.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            shown.forEach { name ->
                                Text(
                                    name, fontSize = 14.sp, color = TextMain,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
        if (meta.key == "proxy-groups" && effective.runtimePresent &&
            effective.runtimeGroups.isNotEmpty()
        ) {
            val groups = effective.runtimeGroups
            val shown = if (q.isBlank()) groups else groups.filter {
                it.name.contains(q, ignoreCase = true) ||
                    it.type.contains(q, ignoreCase = true)
            }
            WhiteCard(contentPadding = 14.dp) {
                Text(
                    "运行时组（只读，共 ${groups.size}）", fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold, color = TextMain,
                )
                Text(
                    "内核当前实际代理组（含覆写注入），只读。",
                    fontSize = 12.sp, color = TextSub,
                    modifier = Modifier.padding(top = 2.dp),
                )
                Spacer(Modifier.height(8.dp))
                if (shown.isEmpty()) {
                    Text("没有匹配「$q」的运行时组。", fontSize = 13.sp, color = TextSub)
                } else {
                    Column(
                        Modifier.fillMaxWidth().heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        shown.forEach { group ->
                            Column {
                                Text(
                                    group.name.ifBlank { "（无名称）" },
                                    fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                                    color = TextMain, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val sub = listOfNotNull(
                                    group.type.takeIf { it.isNotBlank() },
                                    if (group.memberCount >= 0) {
                                        "成员 ${group.memberCount} 个"
                                    } else null,
                                ).joinToString(" · ")
                                if (sub.isNotBlank()) {
                                    Text(sub, fontSize = 12.sp, color = TextSub)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** listeners/proxies/proxy-groups：条目列表 + 搜索 + 增删排序。 */
@Composable
private fun EntryListEditor(
    meta: SectionMeta,
    arr: JArr,
    tick: Int,
    bump: () -> Unit,
    onOpenEntry: (Int) -> Unit,
    footer: (@Composable (String) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    @Suppress("UNUSED_EXPRESSION") tick
    val context = LocalContext.current
    var query by remember(arr) { mutableStateOf("") }
    var showAdd by remember { mutableStateOf(false) }
    var addName by remember { mutableStateOf("") }
    var addType by remember { mutableStateOf("") }
    var deletingIndex by remember { mutableStateOf<Int?>(null) }

    val indexed = arr.items.mapIndexed { i, v -> i to (v as? JObj) }
    val filtered = if (query.isBlank()) indexed else indexed.filter { (_, obj) ->
        obj != null && (obj.str("name").contains(query.trim(), ignoreCase = true) ||
            obj.str("type").contains(query.trim(), ignoreCase = true) ||
            obj.str("server").contains(query.trim(), ignoreCase = true))
    }
    val searching = query.isNotBlank()

    if (showAdd) {
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("新增${meta.title}条目") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = addName, onValueChange = { addName = it },
                        label = { Text("名称 name") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = addType, onValueChange = { addType = it },
                        label = {
                            Text(
                                when (meta.key) {
                                    "proxies" -> "类型 type（如 ss/vmess/trojan）"
                                    "proxy-groups" -> "类型 type（如 select/url-test）"
                                    else -> "类型 type（如 socks/http/mixed）"
                                }
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        "先建 name+type 最小条目，添加后点进条目补齐其余字段，保存才写回。",
                        fontSize = 12.sp, color = TextSub,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val name = addName.trim()
                    val type = addType.trim()
                    if (name.isBlank() || type.isBlank()) {
                        Toast.makeText(context, "名称和类型都要填", Toast.LENGTH_SHORT).show()
                        return@TextButton
                    }
                    if (arr.items.any { (it as? JObj)?.str("name") == name }) {
                        Toast.makeText(context, "已存在同名条目「$name」", Toast.LENGTH_SHORT).show()
                        return@TextButton
                    }
                    val obj = JObj()
                    obj.set("name", JStr(name))
                    obj.set("type", JStr(type))
                    arr.items.add(obj)
                    showAdd = false
                    addName = ""
                    addType = ""
                    bump()
                    onOpenEntry(arr.items.size - 1)
                }) { Text("添加并编辑", color = TealDark, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { showAdd = false }) { Text("取消", color = TextSub) }
            },
        )
    }

    deletingIndex?.let { idx ->
        val obj = arr.items.getOrNull(idx) as? JObj
        AlertDialog(
            onDismissRequest = { deletingIndex = null },
            title = { Text("删除条目") },
            text = {
                Text(
                    "确定从草稿删除「${obj?.str("name") ?: "条目 ${idx + 1}"}」吗？" +
                        "保存后生效，引用它的代理组/规则会在保存校验时提示。",
                    color = TextSub,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (idx in arr.items.indices) arr.items.removeAt(idx)
                    deletingIndex = null
                    bump()
                }) { Text("删除", color = Color(0xFFC62828)) }
            },
            dismissButton = {
                TextButton(onClick = { deletingIndex = null }) { Text("取消", color = TextSub) }
            },
        )
    }

    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                placeholder = { Text("搜索 ${arr.items.size} 个条目…") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(Teal)
                    .clickable { showAdd = true }
                    .padding(horizontal = 16.dp, vertical = 11.dp)
            ) {
                Text(
                    "+ 新增", fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                )
            }
        }
        if (searching) {
            Text(
                "搜索中：排序按钮已停用，清空搜索后可排序",
                fontSize = 12.sp, color = TextSub,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        Spacer(Modifier.height(10.dp))
        if (filtered.isEmpty()) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                WhiteCard {
                    Text(
                        if (arr.items.isEmpty()) "暂无条目，点「+ 新增」添加。"
                        else "没有匹配「${query.trim()}」的条目。",
                        color = TextSub, fontSize = 13.sp,
                    )
                }
                footer?.invoke(query)
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(filtered, key = { _, pair -> pair.first }) { _, (index, obj) ->
                    WhiteCard(
                        modifier = Modifier.clickable { onOpenEntry(index) },
                        contentPadding = 14.dp,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    obj?.str("name")?.ifBlank { "（无名称）" } ?: "（非对象条目）",
                                    fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                                    color = TextMain, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val summary = obj?.let { entrySummary(meta, it) } ?: ""
                                if (summary.isNotBlank()) {
                                    Text(
                                        summary, fontSize = 12.sp, color = TextSub,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(top = 2.dp),
                                    )
                                }
                            }
                            EntryRowActions(
                                canUp = !searching && index > 0,
                                canDown = !searching && index < arr.items.size - 1,
                                onUp = {
                                    val tmp = arr.items[index - 1]
                                    arr.items[index - 1] = arr.items[index]
                                    arr.items[index] = tmp
                                    bump()
                                },
                                onDown = {
                                    val tmp = arr.items[index + 1]
                                    arr.items[index + 1] = arr.items[index]
                                    arr.items[index] = tmp
                                    bump()
                                },
                                onDelete = { deletingIndex = index },
                            )
                        }
                    }
                }
                if (footer != null) {
                    item { footer(query) }
                }
            }
        }
    }
}

/** proxy-providers/rule-providers/sub-rules：对象条目（键=名称）列表。 */
@Composable
private fun MapEntryListEditor(
    meta: SectionMeta,
    obj: JObj,
    tick: Int,
    bump: () -> Unit,
    onOpenEntry: (String) -> Unit,
    footer: (@Composable (String) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    @Suppress("UNUSED_EXPRESSION") tick
    val context = LocalContext.current
    var query by remember(obj) { mutableStateOf("") }
    var showAdd by remember { mutableStateOf(false) }
    var addName by remember { mutableStateOf("") }
    var addType by remember { mutableStateOf("") }
    var deletingKey by remember { mutableStateOf<String?>(null) }
    // sub-rules 条目内嵌规则编辑（不进字段页）
    var openSubRulesKey by remember { mutableStateOf<String?>(null) }

    val keys = obj.keys()
    val filtered = if (query.isBlank()) keys
    else keys.filter { it.contains(query.trim(), ignoreCase = true) }
    val searching = query.isNotBlank()

    if (showAdd) {
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("新增${meta.title}条目") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = addName, onValueChange = { addName = it },
                        label = { Text("条目名称（键名）") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (meta.kind == SectionKind.MAP_OBJ) {
                        OutlinedTextField(
                            value = addType, onValueChange = { addType = it },
                            label = {
                                Text(
                                    if (meta.key == "rule-providers") {
                                        "类型 type（如 http/file/inline）"
                                    } else {
                                        "类型 type（如 http/file）"
                                    }
                                )
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Text(
                        "添加后点进条目补齐字段，保存才写回。",
                        fontSize = 12.sp, color = TextSub,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val name = addName.trim()
                    if (name.isBlank()) {
                        Toast.makeText(context, "条目名称不能为空", Toast.LENGTH_SHORT).show()
                        return@TextButton
                    }
                    if (obj.has(name)) {
                        Toast.makeText(context, "已存在同名条目「$name」", Toast.LENGTH_SHORT).show()
                        return@TextButton
                    }
                    if (meta.kind == SectionKind.MAP_RULES) {
                        obj.set(name, JArr())
                    } else {
                        val type = addType.trim()
                        if (type.isBlank()) {
                            Toast.makeText(context, "类型 type 要填", Toast.LENGTH_SHORT).show()
                            return@TextButton
                        }
                        val entry = JObj()
                        entry.set("type", JStr(type))
                        obj.set(name, entry)
                    }
                    showAdd = false
                    addName = ""
                    addType = ""
                    bump()
                    if (meta.kind == SectionKind.MAP_RULES) openSubRulesKey = name
                    else onOpenEntry(name)
                }) { Text("添加并编辑", color = TealDark, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { showAdd = false }) { Text("取消", color = TextSub) }
            },
        )
    }

    deletingKey?.let { k ->
        AlertDialog(
            onDismissRequest = { deletingKey = null },
            title = { Text("删除条目") },
            text = {
                Text(
                    "确定从草稿删除「$k」吗？保存后生效，" +
                        "引用它的代理组/规则会在保存校验时提示。",
                    color = TextSub,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    obj.remove(k)
                    if (openSubRulesKey == k) openSubRulesKey = null
                    deletingKey = null
                    bump()
                }) { Text("删除", color = Color(0xFFC62828)) }
            },
            dismissButton = {
                TextButton(onClick = { deletingKey = null }) { Text("取消", color = TextSub) }
            },
        )
    }

    val subKey = openSubRulesKey
    if (meta.kind == SectionKind.MAP_RULES && subKey != null) {
        val subArr = obj.get(subKey) as? JArr
        if (subArr == null) {
            openSubRulesKey = null
        } else {
            Column(modifier) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(34.dp).clip(RoundedCornerShape(50))
                            .background(SoftColor.copy(alpha = 0.55f))
                            .clickable { openSubRulesKey = null },
                        contentAlignment = Alignment.Center,
                    ) { LineIcon("back", TextMain, 16.dp) }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        subKey, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                        color = TextMain, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(10.dp))
                RulesEditor(arr = subArr, tick = tick, bump = bump, modifier = Modifier.weight(1f))
            }
            return
        }
    }

    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                placeholder = { Text("搜索 ${keys.size} 个条目…") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(Teal)
                    .clickable { showAdd = true }
                    .padding(horizontal = 16.dp, vertical = 11.dp)
            ) {
                Text(
                    "+ 新增", fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                )
            }
        }
        if (searching) {
            Text(
                "搜索中：排序按钮已停用，清空搜索后可排序",
                fontSize = 12.sp, color = TextSub,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        Spacer(Modifier.height(10.dp))
        if (filtered.isEmpty()) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                WhiteCard {
                    Text(
                        if (keys.isEmpty()) "暂无条目，点「+ 新增」添加。"
                        else "没有匹配「${query.trim()}」的条目。",
                        color = TextSub, fontSize = 13.sp,
                    )
                }
                footer?.invoke(query)
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(filtered, key = { _, k -> k }) { _, k ->
                    val index = obj.entries.indexOfFirst { it.first == k }
                    val value = obj.get(k)
                    WhiteCard(
                        modifier = Modifier.clickable {
                            if (meta.kind == SectionKind.MAP_RULES) openSubRulesKey = k
                            else onOpenEntry(k)
                        },
                        contentPadding = 14.dp,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    k, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                                    color = TextMain, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val summary = when {
                                    meta.kind == SectionKind.MAP_RULES ->
                                        "${(value as? JArr)?.items?.size ?: 0} 条规则"
                                    value is JObj -> entrySummary(meta, value)
                                    else -> ""
                                }
                                if (summary.isNotBlank()) {
                                    Text(
                                        summary, fontSize = 12.sp, color = TextSub,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(top = 2.dp),
                                    )
                                }
                            }
                            EntryRowActions(
                                canUp = !searching && index > 0,
                                canDown = !searching && index < obj.entries.size - 1,
                                onUp = {
                                    val tmp = obj.entries[index - 1]
                                    obj.entries[index - 1] = obj.entries[index]
                                    obj.entries[index] = tmp
                                    bump()
                                },
                                onDown = {
                                    val tmp = obj.entries[index + 1]
                                    obj.entries[index + 1] = obj.entries[index]
                                    obj.entries[index] = tmp
                                    bump()
                                },
                                onDelete = { deletingKey = k },
                            )
                        }
                    }
                }
                if (footer != null) {
                    item { footer(query) }
                }
            }
        }
    }
}

/** rules / sub-rules 条目：字符串规则列表，增删改 + 上下移 + 搜索。 */
@Composable
private fun RulesEditor(
    arr: JArr,
    tick: Int,
    bump: () -> Unit,
    modifier: Modifier = Modifier,
) {
    @Suppress("UNUSED_EXPRESSION") tick
    var query by remember(arr) { mutableStateOf("") }
    var newRule by remember(arr) { mutableStateOf("") }
    var editingIndex by remember { mutableStateOf<Int?>(null) }
    var editText by remember { mutableStateOf("") }
    var deletingIndex by remember { mutableStateOf<Int?>(null) }

    val indexed = arr.items.mapIndexed { i, v -> i to ((v as? JStr)?.value ?: "") }
    val filtered = if (query.isBlank()) indexed
    else indexed.filter { it.second.contains(query.trim(), ignoreCase = true) }
    val searching = query.isNotBlank()

    editingIndex?.let { idx ->
        AlertDialog(
            onDismissRequest = { editingIndex = null },
            title = { Text("编辑规则 ${idx + 1}") },
            text = {
                Column {
                    OutlinedTextField(
                        value = editText, onValueChange = { editText = it },
                        singleLine = false,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        "格式：类型,匹配,目标[,no-resolve]，如 DOMAIN-SUFFIX,example.com,DIRECT",
                        fontSize = 12.sp, color = TextSub,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = editText.trim().isNotBlank(),
                    onClick = {
                        val item = arr.items.getOrNull(idx) as? JStr
                        if (item != null) {
                            item.value = editText.trim()
                            bump()
                        }
                        editingIndex = null
                    },
                ) { Text("确定", color = TealDark, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { editingIndex = null }) { Text("取消", color = TextSub) }
            },
        )
    }

    deletingIndex?.let { idx ->
        val rule = (arr.items.getOrNull(idx) as? JStr)?.value ?: ""
        AlertDialog(
            onDismissRequest = { deletingIndex = null },
            title = { Text("删除规则") },
            text = { Text("确定从草稿删除这条规则吗？\n$rule", color = TextSub) },
            confirmButton = {
                TextButton(onClick = {
                    if (idx in arr.items.indices) arr.items.removeAt(idx)
                    deletingIndex = null
                    bump()
                }) { Text("删除", color = Color(0xFFC62828)) }
            },
            dismissButton = {
                TextButton(onClick = { deletingIndex = null }) { Text("取消", color = TextSub) }
            },
        )
    }

    Column(modifier) {
        OutlinedTextField(
            value = query, onValueChange = { query = it },
            placeholder = { Text("搜索 ${arr.items.size} 条规则…") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = newRule, onValueChange = { newRule = it },
                placeholder = { Text("新增规则，如 MATCH,DIRECT") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            TextButton(
                enabled = newRule.trim().isNotBlank(),
                onClick = {
                    arr.items.add(0, JStr(newRule.trim()))
                    newRule = ""
                    bump()
                },
            ) { Text("加到顶部", color = TealDark, fontWeight = FontWeight.SemiBold, fontSize = 13.sp) }
            TextButton(
                enabled = newRule.trim().isNotBlank(),
                onClick = {
                    arr.items.add(JStr(newRule.trim()))
                    newRule = ""
                    bump()
                },
            ) { Text("加到末尾", color = TealDark, fontWeight = FontWeight.SemiBold, fontSize = 13.sp) }
        }
        if (searching) {
            Text(
                "搜索中：排序按钮已停用，清空搜索后可排序（规则顺序决定匹配优先级）",
                fontSize = 12.sp, color = TextSub,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        Spacer(Modifier.height(10.dp))
        if (filtered.isEmpty()) {
            WhiteCard {
                Text(
                    if (arr.items.isEmpty()) "暂无规则，在上方添加。"
                    else "没有匹配「${query.trim()}」的规则。",
                    color = TextSub, fontSize = 13.sp,
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(filtered, key = { _, pair -> pair.first }) { _, (index, rule) ->
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(CardColor)
                            .border(1.dp, BorderColor.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                            .clickable {
                                editingIndex = index
                                editText = rule
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "${index + 1}",
                            fontSize = 11.sp, color = TextSub,
                            modifier = Modifier.width(34.dp),
                        )
                        Text(
                            rule, fontSize = 12.5.sp, color = TextMain,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(6.dp))
                        EntryRowActions(
                            canUp = !searching && index > 0,
                            canDown = !searching && index < arr.items.size - 1,
                            onUp = {
                                val tmp = arr.items[index - 1]
                                arr.items[index - 1] = arr.items[index]
                                arr.items[index] = tmp
                                bump()
                            },
                            onDown = {
                                val tmp = arr.items[index + 1]
                                arr.items[index + 1] = arr.items[index]
                                arr.items[index] = tmp
                                bump()
                            },
                            onDelete = { deletingIndex = index },
                        )
                    }
                }
            }
        }
    }
}
