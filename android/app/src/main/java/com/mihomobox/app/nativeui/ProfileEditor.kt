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
import androidx.compose.foundation.layout.widthIn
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
// 字段渲染优先按后端 /api/field-catalog 目录逐字段卡片（中文名+
// 说明+右侧控件，未设置不写键）；目录拉取失败/缺区回退通用表单
// 并明示。

private enum class SectionKind { OBJ, LIST_OBJ, MAP_OBJ, MAP_RULES, RULES }

private data class SectionMeta(
    val key: String,
    val title: String,
    val kind: SectionKind,
    val commonKeys: List<String> = emptyList(),
)

/**
 * 出站代理常用字段（跨协议合集）：proxies 区与 proxy-providers 的
 * inline payload 条目共用同一份清单。只是快捷添加候选，已有字段
 * 不在此列也照常可改可删，任意键仍可手动新增。
 */
private val PROXY_COMMON_KEYS = listOf(
    "name", "type", "server", "port", "uuid", "password", "cipher",
    "username", "alterId", "network", "tls", "sni", "servername",
    "flow", "encryption", "packet-encoding", "client-fingerprint",
    "public-key", "short-id", "reality-opts", "ws-opts", "grpc-opts",
    "h2-opts", "http-opts", "xhttp-opts", "plugin", "plugin-opts",
    "udp", "udp-over-tcp", "skip-cert-verify", "name-cert-verify",
    "disable-sni", "alpn", "fingerprint", "congestion-controller",
    "up", "down", "ports", "hop-interval", "auth-str", "obfs",
    "obfs-password", "reduce-rtt", "dialer-proxy", "interface-name",
    "routing-mark", "ip-version", "tfo", "mptcp",
)

private val SECTION_METAS = listOf(
    SectionMeta(
        "global", "全局", SectionKind.OBJ,
        // global 区是全部非分区顶层键，含 tun/profile/hosts 等
        // 非标量键（后端读/写/删都按整区草稿走）。
        listOf(
            "mixed-port", "port", "socks-port", "redir-port", "tproxy-port",
            "allow-lan", "bind-address", "lan-allowed-ips",
            "lan-disallowed-ips", "authentication", "skip-auth-prefixes",
            "mode", "log-level", "ipv6",
            "external-controller", "external-controller-tls",
            "external-controller-cors", "secret",
            "external-ui", "external-ui-url", "external-ui-name",
            "interface-name", "routing-mark", "global-ua",
            "unified-delay", "tcp-concurrent", "find-process-mode",
            "global-client-fingerprint", "inbound-tfo", "inbound-mptcp",
            "keep-alive-interval", "keep-alive-idle", "disable-keep-alive",
            "geodata-mode", "geodata-loader", "geo-auto-update",
            "geo-update-interval", "geox-url",
            "tun", "profile", "ntp", "tls", "hosts",
        ),
    ),
    SectionMeta(
        "dns", "DNS", SectionKind.OBJ,
        listOf(
            "enable", "listen", "ipv6", "enhanced-mode", "fake-ip-range",
            "fake-ip-filter", "fake-ip-filter-mode", "use-hosts",
            "use-system-hosts", "respect-rules", "prefer-h3", "h3",
            "cache-algorithm", "cache-max-size", "default-nameserver",
            "nameserver", "fallback", "fallback-filter",
            "proxy-server-nameserver", "proxy-server-nameserver-policy",
            "direct-nameserver", "direct-nameserver-follow-policy",
            "nameserver-policy",
        ),
    ),
    SectionMeta(
        "sniffer", "域名嗅探", SectionKind.OBJ,
        listOf(
            "enable", "force-dns-mapping", "parse-pure-ip",
            "override-destination", "sniff", "force-domain", "skip-domain",
            "skip-src-address", "skip-dst-address",
        ),
    ),
    SectionMeta(
        "listeners", "入站", SectionKind.LIST_OBJ,
        listOf(
            "name", "type", "listen", "port", "proxy", "rule", "udp",
            "users", "allow-lan", "routing-mark", "cipher", "password",
            "certificate", "private-key", "ws-path", "grpc-service-name",
            "alpn", "reality-config",
        ),
    ),
    SectionMeta(
        "proxies", "出站代理", SectionKind.LIST_OBJ,
        PROXY_COMMON_KEYS,
    ),
    SectionMeta(
        "proxy-providers", "代理集合", SectionKind.MAP_OBJ,
        listOf(
            "type", "url", "path", "interval", "proxy", "health-check",
            "override", "filter", "exclude-filter", "exclude-type",
            "header", "size-limit", "age-secret-key", "payload",
        ),
    ),
    SectionMeta(
        "proxy-groups", "代理组", SectionKind.LIST_OBJ,
        listOf(
            "name", "type", "proxies", "use", "url", "interval",
            "tolerance", "lazy", "filter", "exclude-filter", "exclude-type",
            "icon", "include-all", "include-all-proxies",
            "include-all-providers", "empty-fallback", "disable-udp",
            "hidden", "expected-status", "max-failed-times", "timeout",
        ),
    ),
    SectionMeta("rules", "路由规则", SectionKind.RULES),
    SectionMeta(
        "rule-providers", "规则集合", SectionKind.MAP_OBJ,
        listOf(
            "type", "behavior", "format", "url", "path", "interval",
            "proxy", "header", "size-limit", "payload",
        ),
    ),
    SectionMeta("sub-rules", "子规则", SectionKind.MAP_RULES),
)

// ---------------------------------------------------------------- 字段目录
//
// 后端 GET /api/field-catalog 下发字段目录（中文名/说明/类型/选项），
// 表单按目录逐字段渲染：未设置不写键，点选才写入草稿，清除删键回
// 默认。目录拉取失败或某区缺失时回退通用表单（ObjFields）并明示，
// 不假装有目录。目录外未知键进「其他字段」保留可编辑可删，不丢。
// Schema：{version, sections:{global:{groups:[{title,fields:[{key,
// label,desc,type,options:[{value,label}]}]}]}, dns/sniffer/listeners/
// proxy-providers/proxy-groups/rule-providers 同 global,
// proxies:{common:{groups},protocols:{ss:{label,groups},..}},
// rules:{types:[{value,label,desc,needsValue}],options:[..]},
// sub-rules:{ref:"rules"}}}
// 字段 type：bool3/bool/text/number/select/list/object(带 groups
// 嵌套)/map/payload。解析容错：多余字段忽略，缺字段给默认值，
// list/map 若带 groups 则条目/值按嵌套对象编辑，list 若带
// itemType=number 则条目按数字写，带 options 则多选勾选。

private class CatOption(val value: String, val label: String, val desc: String = "")

private class CatField(
    val key: String,
    val label: String,
    val desc: String,
    val type: String,
    val options: List<CatOption> = emptyList(),
    val groups: List<CatGroup> = emptyList(),
    val itemType: String = "",
    val placeholder: String = "",
)

private class CatGroup(val title: String, val fields: List<CatField>)

private class CatProtocol(val label: String, val groups: List<CatGroup>, val desc: String = "")

private class CatRuleType(
    val value: String,
    val label: String,
    val desc: String = "",
    val needsValue: Boolean = true,
    val needsTarget: Boolean = true,
)

private class CatSection(
    val groups: List<CatGroup> = emptyList(),
    val commonGroups: List<CatGroup> = emptyList(),
    val protocols: Map<String, CatProtocol> = emptyMap(),
    val ruleTypes: List<CatRuleType> = emptyList(),
    val ruleOptions: List<CatOption> = emptyList(),
    val ref: String = "",
)

private class FieldCatalog(val sections: Map<String, CatSection>) {
    /** 取区目录，sub-rules 这类 ref 区跟随指向的区。 */
    fun section(key: String): CatSection? {
        val sec = sections[key] ?: return null
        if (sec.ref.isNotBlank()) return sections[sec.ref] ?: sec
        return sec
    }

    fun protocolLabel(type: String): String =
        sections["proxies"]?.protocols?.get(type)?.label?.ifBlank { type } ?: type

    fun protocolDesc(type: String): String =
        sections["proxies"]?.protocols?.get(type)?.desc ?: ""

    fun protocolOptions(): List<CatOption> =
        sections["proxies"]?.protocols?.map { (k, v) ->
            // desc 带未实现/受限标注（如 openvpn 未实现、ssr 受限集），选项弹窗小字显示。
            CatOption(k, v.label.ifBlank { k }, v.desc)
        } ?: emptyList()

    /**
     * proxies 条目字段组：common 通用组在前（name/server/port 等
     * 要紧字段先看到），协议组在后，同键只留先出现的一份；
     * 未知协议只有 common，其余键进「其他字段」。
     */
    fun proxyGroups(type: String): List<CatGroup> {
        val sec = sections["proxies"] ?: return emptyList()
        val proto = sec.protocols[type]?.groups ?: emptyList()
        val seen = mutableSetOf<String>()
        return (sec.commonGroups + proto).mapNotNull { group ->
            val fields = group.fields.filter { seen.add(it.key) }
            if (fields.isEmpty()) null else CatGroup(group.title, fields)
        }
    }

    /** rules/sub-rules 的类型与选项目录；缺失返回 null 走原文编辑。 */
    fun ruleSection(): CatSection? {
        val sec = section("rules") ?: return null
        return if (sec.ruleTypes.isEmpty()) null else sec
    }
}

/** 字段目录内存缓存一份：进编辑页拉一次，后续分区共用。 */
private object FieldCatalogCache {
    var catalog: FieldCatalog? = null
    var error: String? = null
    var loaded: Boolean = false
}

private fun catBool(v: JVal?, default: Boolean): Boolean = when (v) {
    is JBool -> v.value
    is JStr -> v.value.equals("true", ignoreCase = true)
    else -> default
}

private fun parseCatOptions(v: JVal?): List<CatOption> =
    ((v as? JArr)?.items ?: emptyList()).mapNotNull { item ->
        when (item) {
            is JStr -> CatOption(item.value, item.value)
            is JObj -> {
                val value = when (val raw = item.get("value")) {
                    is JStr -> raw.value
                    is JNum -> raw.raw
                    is JBool -> raw.value.toString()
                    else -> item.str("key")
                }
                if (value.isBlank()) null
                else CatOption(
                    value,
                    item.str("label").ifBlank { value },
                    item.str("desc"),
                )
            }
            else -> null
        }
    }

private fun parseCatField(o: JObj): CatField? {
    val key = o.str("key").ifBlank { o.str("name") }
    if (key.isBlank()) return null
    return CatField(
        key = key,
        label = o.str("label").ifBlank { key },
        desc = o.str("desc").ifBlank { o.str("description") },
        type = o.str("type").ifBlank { "text" }.lowercase(),
        options = parseCatOptions(o.get("options")),
        groups = parseCatGroups(o.get("groups")),
        itemType = o.str("itemType").ifBlank { o.str("item_type") }.lowercase(),
        placeholder = o.str("placeholder"),
    )
}

private fun parseCatGroups(v: JVal?): List<CatGroup> =
    ((v as? JArr)?.items ?: emptyList()).mapNotNull { item ->
        val o = item as? JObj ?: return@mapNotNull null
        val fields = ((o.get("fields") as? JArr)?.items ?: emptyList())
            .mapNotNull { (it as? JObj)?.let(::parseCatField) }
        if (fields.isEmpty()) null
        else CatGroup(o.str("title").ifBlank { o.str("label") }, fields)
    }

/** 区对象取 groups：{groups:[..]} 或直接 {fields:[..]}（无分组）。 */
private fun catGroupsOf(o: JObj?): List<CatGroup> {
    if (o == null) return emptyList()
    val groups = parseCatGroups(o.get("groups"))
    if (groups.isNotEmpty()) return groups
    val fields = ((o.get("fields") as? JArr)?.items ?: emptyList())
        .mapNotNull { (it as? JObj)?.let(::parseCatField) }
    return if (fields.isEmpty()) emptyList() else listOf(CatGroup("", fields))
}

private fun parseCatSection(o: JObj): CatSection {
    val protocolsObj = o.get("protocols") as? JObj
    val protocols = protocolsObj?.entries?.mapNotNull { (k, v) ->
        val po = v as? JObj ?: return@mapNotNull null
        k to CatProtocol(po.str("label").ifBlank { k }, catGroupsOf(po), po.str("desc"))
    }?.toMap() ?: emptyMap()
    val ruleTypes = ((o.get("types") as? JArr)?.items ?: emptyList())
        .mapNotNull { item ->
            val to = item as? JObj ?: return@mapNotNull null
            val value = to.str("value").ifBlank { to.str("key") }
            if (value.isBlank()) null
            else CatRuleType(
                value = value,
                label = to.str("label").ifBlank { value },
                desc = to.str("desc"),
                needsValue = catBool(
                    to.get("needsValue") ?: to.get("needs_value"), true,
                ),
                needsTarget = catBool(
                    to.get("needsTarget") ?: to.get("needs_target"), true,
                ),
            )
        }
    return CatSection(
        groups = catGroupsOf(o),
        commonGroups = catGroupsOf(o.get("common") as? JObj),
        protocols = protocols,
        ruleTypes = ruleTypes,
        ruleOptions = parseCatOptions(o.get("options")),
        ref = o.str("ref"),
    )
}

/** 解析字段目录；形态不对/无区返回 null，调用方回退通用表单并明示。 */
private fun parseFieldCatalog(root: JObj): FieldCatalog? {
    // 容忍后端多包一层 {catalog:{...}} / {data:{...}}
    val holder = if (root.get("sections") is JObj) root
    else listOf("catalog", "data").firstNotNullOfOrNull { k ->
        (root.get(k) as? JObj)?.takeIf { it.get("sections") is JObj }
    } ?: root
    val sectionsObj = holder.get("sections") as? JObj ?: return null
    val sections = sectionsObj.entries.mapNotNull { (k, v) ->
        (v as? JObj)?.let { k to parseCatSection(it) }
    }.toMap()
    return if (sections.isEmpty()) null else patchFieldCatalog(FieldCatalog(sections))
}

/**
 * 目录补丁：后端目录缺失的全局字段在此补齐（inbound-tfo /
 * inbound-mptcp / external-ui-name），xhttp-opts 说明统一标注
 * 已实现。后端日后补上同名字段时不重复添加，xhttp-opts 只改
 * desc 不动其余属性。
 */
private fun patchFieldCatalog(catalog: FieldCatalog): FieldCatalog {
    fun patchField(field: CatField): CatField {
        val groups = field.groups.map { g -> CatGroup(g.title, g.fields.map(::patchField)) }
        return if (field.key == "xhttp-opts") {
            CatField(
                key = field.key,
                label = field.label,
                desc = "XHTTP 传输选项（已实现：stream-one/stream-up/packet-up 等模式可用）",
                type = field.type,
                options = field.options,
                groups = groups,
                itemType = field.itemType,
                placeholder = field.placeholder,
            )
        } else if (groups !== field.groups) {
            CatField(
                field.key, field.label, field.desc, field.type,
                field.options, groups, field.itemType, field.placeholder,
            )
        } else {
            field
        }
    }
    fun patchGroups(groups: List<CatGroup>): List<CatGroup> =
        groups.map { g -> CatGroup(g.title, g.fields.map(::patchField)) }

    val sections = catalog.sections.mapValues { (_, sec) ->
        CatSection(
            groups = patchGroups(sec.groups),
            commonGroups = patchGroups(sec.commonGroups),
            protocols = sec.protocols.mapValues { (_, proto) ->
                CatProtocol(proto.label, patchGroups(proto.groups), proto.desc)
            },
            ruleTypes = sec.ruleTypes,
            ruleOptions = sec.ruleOptions,
            ref = sec.ref,
        )
    }.toMutableMap()

    // 全局区补齐缺失字段。
    val global = sections["global"] ?: CatSection()
    val existing = global.groups.flatMap { it.fields }.map { it.key }.toSet()
    val missing = listOf(
        CatField(
            key = "inbound-tfo",
            label = "入站 TCP Fast Open",
            desc = "入站监听启用 TCP Fast Open（TCP_FASTOPEN）",
            type = "bool3",
        ),
        CatField(
            key = "inbound-mptcp",
            label = "入站 Multipath TCP",
            desc = "入站监听启用 Multipath TCP（MPTCP）",
            type = "bool3",
        ),
        CatField(
            key = "external-ui-name",
            label = "外部 UI 名称",
            desc = "外部控制面板 UI 的名称（external-ui 目录下的面板名）",
            type = "text",
        ),
    ).filter { it.key !in existing }
    if (missing.isNotEmpty()) {
        sections["global"] = CatSection(
            groups = global.groups + CatGroup("入站与界面", missing),
            commonGroups = global.commonGroups,
            protocols = global.protocols,
            ruleTypes = global.ruleTypes,
            ruleOptions = global.ruleOptions,
            ref = global.ref,
        )
    }
    return FieldCatalog(sections)
}

/** 标量值转展示/比对文本（select 选项 value 都是字符串）。 */
private fun scalarText(v: JVal?): String = when (v) {
    is JStr -> v.value
    is JNum -> v.raw
    is JBool -> v.value.toString()
    else -> ""
}

/** 目录字段当前值的一行摘要（未设置由调用方单独显示）。 */
private fun catValueSummary(field: CatField, value: JVal): String = when (value) {
    is JBool -> if (value.value) "开启" else "关闭"
    is JStr -> field.options.firstOrNull { it.value == value.value }?.label
        ?: value.value.ifBlank { "（空）" }
    is JNum -> field.options.firstOrNull { it.value == value.raw }?.label ?: value.raw
    is JArr -> when {
        value.items.isEmpty() -> "空列表"
        field.type == "payload" -> "${value.items.size} 个条目"
        else -> "${value.items.size} 项"
    }
    is JObj -> if (value.entries.isEmpty()) "未设置任何字段"
    else "已设置 ${value.entries.size} 个字段"
    JNull -> "null"
}

/** 未知键值的一行摘要。 */
private fun genericValueSummary(value: JVal): String = when (value) {
    is JStr -> value.value.ifBlank { "（空）" }
    is JNum -> value.raw
    is JBool -> if (value.value) "开启" else "关闭"
    is JArr -> "${value.items.size} 项列表"
    is JObj -> "${value.entries.size} 个字段的对象"
    JNull -> "null"
}

/**
 * 目录表单子页栈帧：object 嵌套/list/map/payload 都进子页，
 * 顶栏保存按钮全程保留。cleanupIfEmpty 在返回时调用——字段原本
 * 未设置、点进来才建的空容器，什么都没填就返回则删键回未设置，
 * 不把空对象/空列表写进草稿。
 */
private sealed class CatFrame {
    abstract val title: String
    abstract val cleanupIfEmpty: (() -> Unit)?
}

private class CatObjFrame(
    override val title: String,
    val obj: JObj,
    val groups: List<CatGroup>,
    val sectionKey: String?,
    val lockedType: Boolean = false,
    val protectName: Boolean = false,
    val onNameRenamed: ((String, String) -> Unit)? = null,
    override val cleanupIfEmpty: (() -> Unit)? = null,
) : CatFrame()

private class CatListFrame(
    override val title: String,
    val arr: JArr,
    val field: CatField?,
    val sectionKey: String? = null,
    override val cleanupIfEmpty: (() -> Unit)? = null,
) : CatFrame()

private class CatMapFrame(
    override val title: String,
    val obj: JObj,
    val field: CatField?,
    val sectionKey: String?,
    override val cleanupIfEmpty: (() -> Unit)? = null,
) : CatFrame()

private class CatPayloadFrame(
    override val title: String,
    val arr: JArr,
    val sectionKey: String?,
    val fieldKey: String = "payload",
    override val cleanupIfEmpty: (() -> Unit)? = null,
) : CatFrame()

/** 未知键的容器值子页：走通用 ValueEditor，不丢数据。 */
private class CatGenericFrame(
    override val title: String,
    val value: JVal,
    val keyName: String?,
    override val cleanupIfEmpty: (() -> Unit)? = null,
) : CatFrame()

/** 条目新增时 type 的目录选项：proxies 用协议清单，其余区用 type 字段选项。 */
private fun catalogTypeOptions(catalog: FieldCatalog?, meta: SectionMeta): List<CatOption>? {
    if (catalog == null) return null
    if (meta.key == "proxies") {
        return catalog.protocolOptions().takeIf { it.isNotEmpty() }
    }
    val groups = catalog.section(meta.key)?.groups ?: return null
    val typeField = groups.flatMap { it.fields }.firstOrNull { it.key == "type" }
    return typeField?.options?.takeIf { it.isNotEmpty() }
}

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
    onTitleClick: (() -> Unit)? = null,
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
        Column(
            Modifier.weight(1f).then(
                if (onTitleClick != null) {
                    Modifier.clip(RoundedCornerShape(10.dp))
                        .clickable { onTitleClick() }
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                } else {
                    Modifier
                }
            )
        ) {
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
internal class InjectedItem(
    val name: String,
    val type: String,
    val memberCount: Int = -1,
    val includeAll: Boolean = false,
)

internal class RuntimeGroup(val name: String, val type: String, val memberCount: Int = -1)

/**
 * effective：覆写/resources 注入后的生效视图（后端新增字段，旧后端
 * 缺失时全默认空，界面退回原文计数）。只读展示，绝不写进草稿——
 * 用户节点由覆写注入时，原文计数为 0 也能看到生效数与注入清单。
 */
internal class EffectiveData(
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
    val dnsSource: String = "config",
    val dnsEnableForced: Boolean = false,
    val snifferSource: String = "config",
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
internal class StructureData(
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

/**
 * 配置表单结构进程缓存（SWR）：再进编辑页先显上次十区计数/生效
 * 视图，后台 loadStructure 刷新替换，不再白屏等 structure 接口。
 * 旧结构只作展示：60 秒内且期间无写操作才可直接进分区编辑，
 * 否则等刷新完成（structureFresh）才放行，防旧草稿保存覆盖新值。
 * 保存/更新/undo 后 loadStructure 自动更新缓存；删除配置失效。
 */
internal object StructureCache {
    class Entry(val data: StructureData, val at: Long, val gen: Long)

    private val map = mutableMapOf<String, Entry>()

    fun get(name: String): Entry? = map[name]

    fun put(name: String, data: StructureData) {
        map[name] = Entry(data, System.currentTimeMillis(), Api.generation())
    }

    fun invalidate(name: String) {
        map.remove(name)
    }

    fun rename(old: String, new: String) {
        map.remove(old)?.let { map[new] = it }
    }

    fun fresh(name: String): Boolean {
        val e = map[name] ?: return false
        return System.currentTimeMillis() - e.at < 60_000 &&
            e.gen == Api.generation()
    }
}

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

/**
 * 保存响应里的提示 notes（如代理集合条目保存后的配额/拉取结果）：
 * 字符串 / 字符串列表 / 映射值都收，后端没回 notes 就返回空、
 * 界面不额外提示。展示前把疑似链接替换掉，真实链接不进提示。
 */
private fun parseSaveNotes(out: JObj): List<String> {
    val lines = mutableListOf<String>()
    fun collect(v: JVal?) {
        when (v) {
            is JStr -> if (v.value.isNotBlank()) lines.add(v.value.trim())
            is JArr -> v.items.forEach { collect(it) }
            is JObj -> v.entries.forEach { (_, value) -> collect(value) }
            else -> Unit
        }
    }
    for (key in listOf("notes", "note", "sync_notes", "sync_note", "sync")) {
        if (out.has(key)) collect(out.get(key))
    }
    return lines.map { redactUrls(it) }
        .filter { it.isNotBlank() }
        .distinct()
}

/** 提示/错误文案展示前替换疑似链接，订阅链接不进弹窗/toast。 */
private fun redactUrls(text: String): String =
    text.replace(Regex("""https?://\S+"""), "「订阅链接」")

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
    val eff = root.get("effective") as? JObj
    if (eff == null) {
        return EffectiveData(
            injectedRulesRaw = rawRules,
            injectedRulesEffective = rawRules,
        )
    }
    val countsObj = eff.get("counts") as? JObj
    val counts = SECTION_METAS.mapNotNull { meta ->
        jInt(countsObj?.get(meta.key))?.let { meta.key to it }
    }.toMap()
    val ov = eff.get("override") as? JObj
    val inj = eff.get("injected") as? JObj
    val injRules = inj?.get("rules") as? JObj
    val runtime = eff.get("runtime") as? JObj
    val dnsInfo = eff.get("dns") as? JObj
    val snInfo = eff.get("sniffer") as? JObj
    val nodes = jStrList(runtime?.get("nodes"))
    val injectedMap = listOf(
        "proxies", "proxy-providers", "proxy-groups", "rule-providers", "listeners",
    ).associateWith { parseInjectedItems(inj?.get(it)) }
    return EffectiveData(
        counts = counts,
        overridePresent = ov?.bool("present") ?: false,
        overrideEnabled = ov?.bool("enabled") ?: false,
        overrideKind = ov?.str("kind") ?: "",
        overrideName = ov?.str("name") ?: "",
        resourcesPresent = eff.bool("resources_present"),
        warnings = jStrList(eff.get("warnings")),
        injected = injectedMap,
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
        dnsSource = dnsInfo?.str("source")?.ifBlank { "config" } ?: "config",
        dnsEnableForced = dnsInfo?.bool("enable_forced") ?: false,
        snifferSource = snInfo?.str("source")?.ifBlank { "config" } ?: "config",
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
 * 订阅编辑整页：标题处点配置名改名（PATCH），表单顶部按钮行
 * （编辑 YAML / 覆写 / 全部更新），下方十区列表。订阅链接不在
 * 这里填——去代理集合区新增条目、url 填订阅链接即可。
 * 分区点进去是草稿编辑页，保存才 PUT 整区。
 */
@Composable
internal fun ProfileEditPage(
    profile: Profile,
    onBack: () -> Unit,
    onOpenYaml: (Profile) -> Unit,
    onOpenResources: (String, Boolean) -> Unit,
    // YAML 弹窗保存成功后父级递增：本页只刷新 structure，
    // 不整页重建；分区草稿以新基准重建，
    // 防旧草稿保存时覆盖刚粘贴的内容。
    yamlSavedEpoch: Int = 0,
    // 文件管理模式：filePath 非空时同一套十区表单编辑数据目录里的
    // yaml 文件，保存回原文件（不重启内核、不走订阅修改层）；
    // profile 仅占位传文件名。
    filePath: String? = null,
) {
    val fileMode = filePath != null
    val cacheKey = if (filePath != null) "file:$filePath" else profile.name
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var currentName by remember { mutableStateOf(profile.name) }
    // 改名弹窗（点标题打开，PATCH 只提交 name）
    var showRename by remember { mutableStateOf(false) }
    var renameText by remember { mutableStateOf(profile.name) }
    var renameBusy by remember { mutableStateOf(false) }
    var refreshAllBusy by remember { mutableStateOf(false) }
    var refreshBusy by remember { mutableStateOf(false) }
    var overrideBusy by remember { mutableStateOf(false) }

    // SWR：先显进程缓存的旧结构，后台 loadStructure 刷新替换
    var structure by remember {
        mutableStateOf(StructureCache.get(cacheKey)?.data)
    }
    var structureFresh by remember {
        mutableStateOf(StructureCache.fresh(cacheKey))
    }
    var structureError by remember { mutableStateOf<String?>(null) }
    var structureBusy by remember { mutableStateOf(false) }
    var openSection by remember { mutableStateOf<SectionMeta?>(null) }
    // 保存/undo 后递增，强制分区页以新基准重建草稿
    var reloadEpoch by remember { mutableIntStateOf(0) }
    var undoBusy by remember { mutableStateOf(false) }
    var resultWarnings by remember { mutableStateOf<List<String>>(emptyList()) }
    var resultTitle by remember { mutableStateOf("") }
    // 字段目录：进编辑页拉一次，内存缓存一份（FieldCatalogCache）
    var catalog by remember { mutableStateOf(FieldCatalogCache.catalog) }
    var catalogError by remember { mutableStateOf(FieldCatalogCache.error) }
    var catalogEpoch by remember { mutableIntStateOf(0) }

    suspend fun loadStructure() {
        // 缓存过期或期间有写操作（保存/更新后）：刷新完成前不放行
        // 进分区编辑，防拿旧草稿保存覆盖新值；展示仍用旧结构秒显。
        if (!StructureCache.fresh(cacheKey)) structureFresh = false
        structureBusy = true
        try {
            val text = Api.requestText(
                "GET",
                if (filePath != null) {
                    "/api/files/structure?path=" + Api.enc(filePath)
                } else {
                    "/api/profiles/" + Api.enc(currentName) + "/structure"
                },
                timeoutMs = 15_000,
            )
            val parsed = parseStructure(parseJVal(text) as JObj)
            structure = parsed
            StructureCache.put(cacheKey, parsed)
            structureFresh = true
            structureError = null
        } catch (e: Exception) {
            if (structure == null) structureError = friendlyError(e)
            else showErrorToast(context, e)
        } finally {
            structureBusy = false
        }
    }

    LaunchedEffect(Unit) { loadStructure() }

    LaunchedEffect(yamlSavedEpoch) {
        if (yamlSavedEpoch > 0) {
            reloadEpoch++
            loadStructure()
        }
    }

    LaunchedEffect(catalogEpoch) {
        if (FieldCatalogCache.loaded) {
            catalog = FieldCatalogCache.catalog
            catalogError = FieldCatalogCache.error
            return@LaunchedEffect
        }
        var cancelled = false
        try {
            val text = Api.requestText(
                "GET", "/api/field-catalog", timeoutMs = 15_000,
            )
            val parsed = parseFieldCatalog(parseJVal(text) as? JObj ?: JObj())
            if (parsed == null) {
                FieldCatalogCache.error = "目录格式无法识别"
                catalogError = FieldCatalogCache.error
            } else {
                FieldCatalogCache.catalog = parsed
                FieldCatalogCache.error = null
                catalog = parsed
                catalogError = null
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) {
                cancelled = true
                throw e
            }
            FieldCatalogCache.error = friendlyError(e).ifBlank { "拉取失败" }
            catalogError = FieldCatalogCache.error
        } finally {
            if (!cancelled) FieldCatalogCache.loaded = true
        }
    }

    fun doUndo() {
        if (undoBusy) return
        undoBusy = true
        scope.launch {
            try {
                val text = Api.requestText(
                    "POST",
                    if (filePath != null) {
                        "/api/files/structure/undo?path=" + Api.enc(filePath)
                    } else {
                        "/api/profiles/" + Api.enc(currentName) + "/structure/undo"
                    },
                    // 后端等内核重启完成才回报，超时给足 60s
                    "{}", 60_000,
                )
                val out = parseJVal(text) as JObj
                val warnings = ((out.get("warnings") as? JArr)?.items
                    ?.mapNotNull { (it as? JStr)?.value } ?: emptyList())
                Toast.makeText(
                    context,
                    if (fileMode) "已撤销，文件恢复到上次保存前" else if (out.bool("restarted")) "已撤销并重启内核" else "已撤销上一次保存",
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

    fun renameProfile() {
        val name = renameText.trim()
        if (name.isEmpty()) {
            Toast.makeText(context, "配置名称不能为空", Toast.LENGTH_SHORT).show()
            return
        }
        if (name == currentName) {
            showRename = false
            return
        }
        val payload = JObj()
        payload.set("name", JStr(name))
        renameBusy = true
        scope.launch {
            try {
                val text = Api.requestText(
                    "PATCH", "/api/profiles/" + Api.enc(currentName),
                    payload.toJson(), 30_000,
                )
                val out = parseJVal(text) as JObj
                val newName = out.str("name").ifBlank { name }
                StructureCache.rename(currentName, newName)
                currentName = newName
                showRename = false
                Toast.makeText(
                    context,
                    if (out.bool("restarted")) "已改名并重启内核" else "已改名",
                    Toast.LENGTH_SHORT,
                ).show()
                val notes = parseSaveNotes(out)
                if (notes.isNotEmpty()) {
                    resultTitle = "改名提示"
                    resultWarnings = notes
                }
                reloadEpoch++
                loadStructure()
            } catch (e: Exception) {
                val errs = (e as? Api.ApiException)?.errors ?: emptyList()
                if (errs.isNotEmpty()) {
                    resultTitle = "改名失败"
                    resultWarnings = errs
                } else {
                    showErrorToast(context, e)
                }
            } finally {
                renameBusy = false
            }
        }
    }

    if (showRename) {
        AlertDialog(
            onDismissRequest = { if (!renameBusy) showRename = false },
            title = { Text("修改配置名称") },
            text = {
                OutlinedTextField(
                    value = renameText, onValueChange = { renameText = it },
                    label = { Text("名称 name") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !renameBusy,
                    onClick = { renameProfile() },
                ) {
                    Text(
                        if (renameBusy) "保存中…" else "保存",
                        color = TealDark, fontWeight = FontWeight.SemiBold,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !renameBusy,
                    onClick = { showRename = false },
                ) { Text("取消", color = TextSub) }
            },
        )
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
                    saveUrl = filePath?.let {
                        "/api/files/structure?path=" + Api.enc(it)
                    },
                    fileMode = fileMode,
                    meta = section,
                    initial = data.sections.get(section.key)?.deepCopy() ?: JNull,
                    effective = data.effective,
                    note = data.notes[section.key] ?: "",
                    undoAvailable = data.undoAvailable,
                    undoBusy = undoBusy,
                    catalog = catalog,
                    catalogError = catalogError,
                    onRetryCatalog = {
                        FieldCatalogCache.loaded = false
                        FieldCatalogCache.error = null
                        catalogError = null
                        catalogEpoch++
                    },
                    onUndo = { doUndo() },
                    onBack = { openSection = null },
                    onSaved = { warnings, restarted, saveNotes ->
                        Toast.makeText(
                            context,
                            if (fileMode) "已保存回文件" else if (restarted) "已保存并重启内核" else "已保存",
                            Toast.LENGTH_SHORT,
                        ).show()
                        // 后端回的 notes（如条目配额/拉取结果）逐条展示，
                        // 没回 notes 就只有 warnings 时才弹。
                        val lines = saveNotes + warnings
                        if (lines.isNotEmpty()) {
                            resultTitle = "保存成功，有提示"
                            resultWarnings = lines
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

    fun openYamlFromEditor() {
        onOpenYaml(profile.copy(name = currentName))
    }

    // 右上刷新 = 真更新本条订阅：后端按代理集合主 http 条目链接
    // 本地直连拉取（不经任何代理、不用先挂代理），更新后重读表单。
    // 以前这里只是 loadStructure 重读表单，用户误认已更新。
    fun refreshSubscription() {
        if (fileMode) {
            scope.launch { loadStructure() }
            return
        }
        if (refreshBusy || refreshAllBusy) return
        refreshBusy = true
        scope.launch {
            try {
                val text = Api.requestText(
                    "POST",
                    "/api/profiles/" + Api.enc(currentName) + "/refresh",
                    // 直连拉取 20s + 等内核重启 30s，超时给足 60s
                    "{}", 60_000,
                )
                val out = parseJVal(text) as? JObj
                val warnings = jStrList(out?.get("warnings"))
                    .map { redactUrls(it) }.filter { it.isNotBlank() }
                val msg = when {
                    out?.bool("restarted") == true -> "订阅已更新并重启内核，新节点已生效"
                    out?.bool("active") != true ->
                        "订阅已更新（非当前配置，启用后生效）"
                    out.bool("kernel_running") != true ->
                        "订阅已更新，内核未运行，启动后生效"
                    else -> "订阅已更新"
                }
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                if (warnings.isNotEmpty()) {
                    resultTitle = "订阅已更新，有提示"
                    resultWarnings = warnings
                }
                reloadEpoch++
                loadStructure()
            } catch (e: Exception) {
                val errs = (e as? Api.ApiException)?.errors ?: emptyList()
                if (errs.isNotEmpty()) {
                    resultTitle = "更新订阅失败"
                    resultWarnings = errs.map { redactUrls(it) }
                } else {
                    showErrorToast(
                        context,
                        Exception(redactUrls(friendlyError(e))),
                    )
                }
            } finally {
                refreshBusy = false
            }
        }
    }

    fun refreshAll() {
        if (refreshAllBusy || refreshBusy) return
        refreshAllBusy = true
        scope.launch {
            try {
                val text = Api.requestText(
                    "POST", "/api/profiles/refresh-all",
                    "{}", 180_000,
                )
                val out = parseJVal(text) as? JObj
                val total = (out?.get("total") as? JNum)?.toLongOrNull() ?: 0
                val success = (out?.get("success") as? JNum)?.toLongOrNull() ?: 0
                val failed = (out?.get("failed") as? JNum)?.toLongOrNull() ?: 0
                val skipped = (out?.get("skipped") as? JNum)?.toLongOrNull() ?: 0
                // 逐条结果明示：哪条失败/跳过、哪条更新了但没生效
                // （内核未运行/非当前配置在 warnings 里），不再只报总数。
                val lines = mutableListOf(
                    "共 $total 条：成功 $success，失败 $failed，跳过 $skipped" +
                        "（全部本地直连拉取，不经代理）"
                )
                val results = (out?.get("results") as? JArr)?.items ?: emptyList()
                for (item in results) {
                    val r = item as? JObj ?: continue
                    val name = r.str("name").ifBlank { "（未命名）" }
                    when {
                        r.bool("skipped") ->
                            lines.add("「$name」跳过：${redactUrls(r.str("error").ifBlank { "没有订阅链接" })}")
                        r.str("error").isNotBlank() ->
                            lines.add("「$name」失败：${redactUrls(r.str("error"))}")
                        r.bool("restarted") ->
                            lines.add("「$name」已更新并重启内核，新节点已生效")
                        else -> lines.add("「$name」已更新")
                    }
                    jStrList(r.get("warnings")).forEach { w ->
                        if (w.isNotBlank()) lines.add("「$name」${redactUrls(w)}")
                    }
                }
                resultTitle = "全部更新完成"
                resultWarnings = lines.distinct()
                reloadEpoch++
                loadStructure()
            } catch (e: Exception) {
                showErrorToast(context, e)
            } finally {
                refreshAllBusy = false
            }
        }
    }

    fun closeOverride() {
        if (overrideBusy) return
        overrideBusy = true
        scope.launch {
            try {
                Api.requestText(
                    "PUT", "/api/override",
                    "{\"override\":null}", 30_000,
                )
                Toast.makeText(
                    context, "已关闭覆写，当前配置原文生效",
                    Toast.LENGTH_SHORT,
                ).show()
                reloadEpoch++
                loadStructure()
            } catch (e: Exception) {
                showErrorToast(context, e)
            } finally {
                overrideBusy = false
            }
        }
    }


    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 8.dp)) {
        EditorTopBar(
            title = currentName,
            subtitle = if (fileMode) {
                "文件管理 · 配置表单 · 保存回文件"
            } else {
                "编辑订阅" +
                    (if (structure?.active == true) " · 使用中" else "") +
                    " · 点标题改名"
            },
            onBack = onBack,
            onTitleClick = if (fileMode) {
                null
            } else {
                {
                    renameText = currentName
                    showRename = true
                }
            },
        ) {
            // 右上刷新 = 更新本条订阅（直连），不是重读表单；
            // 更新完自动 loadStructure。副标题/下方说明写明区别。
            Box(
                Modifier.size(38.dp).clip(RoundedCornerShape(50))
                    .background(SoftColor.copy(alpha = 0.55f))
                    .alpha(if (structureBusy || refreshBusy || refreshAllBusy) 0.5f else 1f)
                    .clickable(enabled = !structureBusy && !refreshBusy && !refreshAllBusy) {
                        refreshSubscription()
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (structureBusy || refreshBusy) {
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
                    Spacer(Modifier.height(4.dp))
                } else {
                    Text(
                        if (fileMode) {
                            "按区可视化编辑这个文件，改动先落草稿，进分区页点保存才写回原文件；" +
                                "保存不重启内核。"
                        } else {
                            "按区可视化编辑订阅原文，改动先落草稿，进分区页点保存才写回；" +
                                "本地改动会在更新订阅后自动重放。"
                        },
                        fontSize = 12.sp, color = TextSub,
                        modifier = Modifier.padding(top = 6.dp, bottom = 4.dp),
                    )
                }
                // 表单顶部按钮行：编辑 YAML / 覆写 / 全部更新。
                // 订阅链接不在表单里填，去代理集合区新增条目填 url。
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    @Composable
                    fun topBtn(
                        icon: String,
                        label: String,
                        busy: Boolean = false,
                        act: () -> Unit,
                    ) {
                        Row(
                            Modifier.weight(1f).clip(RoundedCornerShape(50))
                                .background(SoftColor.copy(alpha = 0.55f))
                                .alpha(if (busy) 0.5f else 1f)
                                .clickable(enabled = !busy) { act() }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            if (busy) {
                                CircularProgressIndicator(
                                    color = Teal, modifier = Modifier.size(16.dp),
                                )
                            } else {
                                LineIcon(icon, TealDark, 16.dp)
                            }
                            Spacer(Modifier.width(5.dp))
                            Text(
                                label, fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold, color = TealDark,
                                maxLines = 1,
                            )
                        }
                    }
                    if (fileMode) {
                        topBtn("refresh", "刷新表单", busy = structureBusy) {
                            scope.launch { loadStructure() }
                        }
                    } else {
                    topBtn("code", "编辑 YAML") { openYamlFromEditor() }
                    topBtn(
                        "resource",
                        if (structure?.effective?.overrideEnabled == true) {
                            "覆写与扩展·开"
                        } else {
                            "覆写与扩展"
                        },
                    ) { onOpenResources(currentName, true) }
                    topBtn(
                        "refresh",
                        if (refreshAllBusy) "更新中…" else "全部更新",
                        busy = refreshAllBusy,
                    ) { refreshAll() }
                    }
                }
                Text(
                    if (fileMode) {
                        "订阅链接去「代理集合」区新增条目、url 填订阅链接即可" +
                            "（proxy 没填保存时自动写 DIRECT 直连）；" +
                            "保存后写回原文件。"
                    } else {
                        "订阅链接去「代理集合」区新增条目、url 填订阅链接即可" +
                            "（proxy 没填保存时自动写 DIRECT 直连）；" +
                            "右上刷新=更新本条订阅、全部更新=更新所有配置，" +
                            "都是本地直连拉取，不用先挂代理。"
                    },
                    fontSize = 12.sp, color = TextSub,
                    modifier = Modifier.padding(top = 8.dp),
                )
                if (structure?.effective?.overrideEnabled == true) {
                    TextButton(
                        enabled = !overrideBusy,
                        onClick = { closeOverride() },
                    ) {
                        Text(
                            if (overrideBusy) "关闭中…" else "关闭覆写（当前原文被盖住）",
                            color = TealDark, fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier.fillMaxWidth().height(1.dp)
                        .background(BorderColor.copy(alpha = 0.5f))
                )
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
                                .alpha(if (structureFresh) 1f else 0.55f)
                                .clickable(enabled = structureFresh) {
                                    openSection = meta
                                }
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
    saveUrl: String? = null,
    fileMode: Boolean = false,
    meta: SectionMeta,
    initial: JVal,
    effective: EffectiveData,
    note: String,
    undoAvailable: Boolean,
    undoBusy: Boolean,
    // 字段目录（null = 未拉到/拉取失败，回退通用表单并明示）
    catalog: FieldCatalog? = null,
    catalogError: String? = null,
    onRetryCatalog: () -> Unit = {},
    onUndo: () -> Unit,
    onBack: () -> Unit,
    onSaved: (warnings: List<String>, restarted: Boolean, saveNotes: List<String>) -> Unit,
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
    // 目录表单子页栈（object/list/map/payload 嵌套页）
    var catStack by remember { mutableStateOf<List<CatFrame>>(emptyList()) }

    // 本区目录解析：缺区/缺字段组时回退通用表单，原因明示在页顶
    val catSection = catalog?.section(meta.key)
    val ruleSection = catalog?.ruleSection()
    // 目录字段全显：global 的 tun/profile/hosts 等 object/map/list
    // 字段和标量字段一样进草稿，后端整区读写（含删键）。
    val objGroups = if (meta.kind == SectionKind.OBJ) {
        catSection?.groups?.takeIf { it.isNotEmpty() }
    } else null
    fun entryGroupsFor(entry: JObj): List<CatGroup>? {
        if (catalog == null) return null
        return if (meta.key == "proxies") {
            catalog.proxyGroups(entry.str("type")).takeIf { it.isNotEmpty() }
        } else {
            catSection?.groups?.takeIf { it.isNotEmpty() }
        }
    }
    val catalogUsable = when (meta.kind) {
        SectionKind.OBJ -> objGroups != null
        SectionKind.RULES, SectionKind.MAP_RULES -> ruleSection != null
        else -> catalog != null && catSection != null &&
            if (meta.key == "proxies") {
                catSection.commonGroups.isNotEmpty() ||
                    catSection.protocols.isNotEmpty()
            } else {
                catSection.groups.isNotEmpty()
            }
    }
    val catalogNotice: String? = when {
        catalog == null && catalogError == null ->
            "字段目录加载中，暂用通用表单…"
        catalogError != null ->
            "字段目录加载失败（$catalogError），已回退通用表单。"
        !catalogUsable ->
            "字段目录缺少「${meta.title}」区字段，已回退通用表单。"
        else -> null
    }

    @Composable
    fun CatalogNoticeBox() {
        val notice = catalogNotice ?: return
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            NoticeBox(listOf(notice), danger = false)
            if (catalogError != null) {
                TextButton(onClick = onRetryCatalog) {
                    Text(
                        "重试拉取字段目录", color = TealDark,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }

    fun pushFrame(frame: CatFrame) {
        catStack = catStack + frame
    }

    fun popFrame() {
        val top = catStack.lastOrNull() ?: return
        catStack = catStack.dropLast(1)
        // 原本未设置、点进来建的空容器，空着返回删键回未设置
        top.cleanupIfEmpty?.invoke()
    }
    // DNS/嗅探来源明示：App 设置或覆写盖住时，表单保存会自动切回跟随配置（覆写需去覆写改）。
    val sourceNotice: String? = if (fileMode) {
        when (meta.key) {
            "dns", "sniffer" ->
                "文件模式：保存只写回文件。"
            else -> null
        }
    } else when (meta.key) {
        "dns" -> when (effective.dnsSource) {
            "app" -> "当前生效：App DNS 设置（盖住订阅配置）。在此保存将自动切回跟随配置，改动才生效。"
            "override" -> "当前生效：覆写 DNS（盖住订阅配置）。在此保存订阅 DNS 不会生效，去覆写里改 dns 段。"
            else -> "当前生效：跟随配置，保存后重启内核生效。" +
                if (effective.dnsEnableForced) "配置 enable:false 已被 TUN 强制开启。" else ""
        }
        "sniffer" -> when (effective.snifferSource) {
            "app" -> "当前生效：App 嗅探设置（盖住订阅配置）。在此保存将自动切回跟随配置。"
            "override" -> "当前生效：覆写嗅探（盖住订阅配置）。在此保存不会生效，去覆写里改。"
            else -> "当前生效：跟随配置，保存后重启内核生效。"
        }
        else -> null
    }
    // 覆写注入/运行时只读区（列表下方，不进草稿）：proxies 恒显示
    // （含内核未运行提示），其余区有注入（或运行时组）才显示。
    val readOnlyFooter: (@Composable (String) -> Unit)? =
        if (!fileMode && (meta.key == "proxies" ||
            effective.injected[meta.key]?.isNotEmpty() == true ||
            (meta.key == "proxy-groups" && effective.runtimePresent &&
                effective.runtimeGroups.isNotEmpty()))
        ) {
            { q -> ReadOnlyEffectiveFooter(meta, effective, q) }
        } else null

    fun tryBack() {
        if (catStack.isNotEmpty()) {
            popFrame()
        } else if (openEntryIndex != null || openEntryKey != null) {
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
                    saveUrl ?: ("/api/profiles/" + Api.enc(profileName) + "/structure"),
                    body.toJson(), 60_000,
                )
                val out = parseJVal(text) as JObj
                val warnings = ((out.get("warnings") as? JArr)?.items
                    ?.mapNotNull { (it as? JStr)?.value } ?: emptyList())
                onSaved(warnings, out.bool("restarted"), parseSaveNotes(out))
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
                        "保存后将删除原文全部非分区顶层键（mode、端口、" +
                            "tun/profile/hosts 等），分区键不受影响。"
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

    // 目录表单子页（object/list/map/payload），盖在分区/条目页之上
    val topFrame = catStack.lastOrNull()
    if (topFrame != null && catalog != null) {
        CatFramePage(
            frame = topFrame,
            meta = meta,
            catalog = catalog,
            tick = tick,
            bump = bump,
            dirty = dirty,
            saveErrors = saveErrors,
            pushFrame = { pushFrame(it) },
            onBack = { popFrame() },
            saveButton = { SaveButton(dirty = dirty, busy = saveBusy) { save() } },
        )
        return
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
                if (meta.key == "proxy-providers") {
                    Text(
                        "订阅条目：type 选 http、url 填订阅链接即可，" +
                            "保存后按提示看配额/拉取结果；代理组 use 选本条目名即可用。",
                        fontSize = 12.sp, color = TextSub,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                    )
                }
                if (catalogNotice != null) {
                    CatalogNoticeBox()
                    Spacer(Modifier.height(10.dp))
                }
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // MAP 区条目名就是键名，改名走键改名 + renames 登记
                    if (entryKey != null) {
                        WhiteCard {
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
                        }
                    }
                    val entryGroups = entryGroupsFor(entryObj)
                    if (catalog != null && entryGroups != null) {
                        CatalogObjFields(
                            obj = entryObj,
                            groups = entryGroups,
                            tick = tick,
                            bump = bump,
                            catalog = catalog,
                            sectionKey = meta.key,
                            // 已有代理条目协议锁定，不可改
                            lockedType = meta.key == "proxies" &&
                                entryObj.str("type").isNotBlank(),
                            protectName = true,
                            onNameRenamed = if (entryKey == null) {
                                { old, new -> recordRename(renames, old, new) }
                            } else null,
                            pushFrame = { pushFrame(it) },
                        )
                    } else {
                        WhiteCard {
                            ObjFields(
                                obj = entryObj,
                                tick = tick,
                                bump = bump,
                                commonKeys = meta.commonKeys,
                                depth = 0,
                                sectionKey = meta.key,
                                onNameRenamed = { old, new ->
                                    recordRename(renames, old, new)
                                },
                            )
                        }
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
        if (sourceNotice != null) {
            NoticeBox(listOf(sourceNotice), danger = false)
            Spacer(Modifier.height(10.dp))
        }
        if (catalogNotice != null) {
            CatalogNoticeBox()
            Spacer(Modifier.height(10.dp))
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
                    if (catalog != null && objGroups != null) {
                        CatalogObjFields(
                            obj = d, groups = objGroups, tick = tick,
                            bump = bump, catalog = catalog,
                            sectionKey = meta.key,
                            pushFrame = { pushFrame(it) },
                        )
                    } else {
                        WhiteCard {
                            ObjFields(
                                obj = d, tick = tick, bump = bump,
                                commonKeys = meta.commonKeys, depth = 0,
                                onNameRenamed = null, sectionKey = meta.key,
                            )
                        }
                    }
                    DeleteSectionRow(meta.title) { confirmDeleteSection = true }
                    Spacer(Modifier.height(8.dp))
                }
            }
            meta.kind == SectionKind.RULES && d is JArr -> {
                RulesEditor(
                    arr = d, tick = tick, bump = bump,
                    modifier = Modifier.weight(1f),
                    ruleSection = ruleSection,
                )
                DeleteSectionRow(meta.title) { confirmDeleteSection = true }
            }
            meta.kind == SectionKind.LIST_OBJ && d is JArr -> {
                EntryListEditor(
                    meta = meta, arr = d, tick = tick, bump = bump,
                    onOpenEntry = { openEntryIndex = it },
                    footer = readOnlyFooter,
                    modifier = Modifier.weight(1f),
                    protocolOptions = catalogTypeOptions(catalog, meta),
                )
                DeleteSectionRow(meta.title) { confirmDeleteSection = true }
            }
            (meta.kind == SectionKind.MAP_OBJ || meta.kind == SectionKind.MAP_RULES) && d is JObj -> {
                MapEntryListEditor(
                    meta = meta, obj = d, tick = tick, bump = bump,
                    onOpenEntry = { openEntryKey = it },
                    footer = readOnlyFooter,
                    modifier = Modifier.weight(1f),
                    typeOptions = catalogTypeOptions(catalog, meta),
                    ruleSection = ruleSection,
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

/**
 * 嵌套对象按父键名给常用字段清单，任意深度都显示快捷添加。
 * 键名即 mihomo 配置里的父键（health-check / ws-opts / sniff 的
 * HTTP 等）；不在表里的嵌套对象（nameserver-policy 的域名键等
 * 任意键对象）不给候选，仍可手动新增任意键。
 * users / proxy-name / payload 是对象列表：清单给的是列表条目
 * 对象的字段（经 GenericListEditor 把父键名传给条目）。
 */
private fun nestedCommonKeys(
    parentKey: String?,
    sectionKey: String? = null,
): List<String> = when (parentKey) {
    "health-check" -> listOf(
        "enable", "url", "interval", "timeout", "lazy", "expected-status",
    )
    "override" -> listOf(
        "additional-prefix", "additional-suffix", "proxy-name",
        "skip-cert-verify", "name-cert-verify", "udp", "udp-over-tcp",
        "tfo", "mptcp", "dialer-proxy", "interface-name", "routing-mark",
        "ip-version", "down", "up", "prefer-h3", "alpn", "override-expr",
    )
    // provider 的 header 值是字符串列表；ws/http 的 headers 值是字符串
    "header" -> listOf("User-Agent", "Authorization", "X-Age-Public-Key")
    "headers" -> listOf("Host", "User-Agent")
    "ws-opts" -> listOf(
        "path", "headers", "max-early-data", "early-data-header-name",
        "v2ray-http-upgrade", "v2ray-http-upgrade-fast-open",
    )
    "grpc-opts" -> listOf("grpc-service-name")
    "reality-opts" -> listOf("public-key", "short-id")
    "plugin-opts" -> listOf(
        "mode", "host", "path", "tls", "skip-cert-verify", "mux", "headers",
    )
    "http-opts" -> listOf("method", "path", "headers", "keep-alive")
    "h2-opts" -> listOf("host", "path")
    "xhttp-opts" -> listOf("path", "host", "mode", "headers")
    "sniff" -> listOf("HTTP", "TLS", "QUIC")
    "HTTP", "TLS", "QUIC", "http", "quic" ->
        listOf("ports", "override-destination")
    // global 的 tls 是证书对象；sniffer 的 tls 是嗅探子对象
    "tls" -> if (sectionKey == "global") {
        listOf("certificate", "private-key", "ech-key")
    } else {
        listOf("ports", "override-destination")
    }
    "tun" -> listOf(
        "enable", "device", "stack", "auto-route",
        "auto-detect-interface", "strict-route", "dns-hijack", "mtu",
        "inet4-address", "inet6-address", "endpoint-independent-nat",
        "udp-timeout", "route-address", "route-exclude-address",
    )
    "profile" -> listOf("store-selected", "store-fake-ip")
    "ntp" -> listOf("enable", "server", "port", "interval", "write-to-system")
    "geox-url" -> listOf("geoip", "geosite", "mmdb", "asn")
    "external-controller-cors" ->
        listOf("allow-origins", "allow-private-network")
    "fallback-filter" -> listOf(
        "geoip", "geoip-code", "geosite", "ipcidr", "domain",
        "fallback-lazy-query",
    )
    "users" -> listOf("username", "password", "uuid", "flow")
    "proxy-name" -> listOf("pattern", "target")
    "reality-config" -> listOf("dest", "private-key", "short-id", "server-names")
    // inline payload 条目是代理对象时给代理字段；规则集合的
    // payload 是字符串列表，条目不是对象、不会走到这里。
    "payload" -> PROXY_COMMON_KEYS
    else -> emptyList()
}

/**
 * 常用字段缺失时快捷添加的默认值推断（只决定初始值，之后可改可删）。
 * [parentKey] 是当前对象在配置里的父键名，用于同名键不同形态的
 * 区分：http-opts 的 path 是列表、其余 path 是文本；h2-opts 的
 * host 是列表、plugin-opts/xhttp-opts 的 host 是文本；sniff 的
 * ports 是列表、hysteria 的 ports 是端口段文本；reality-config
 * 的 short-id 是列表、reality-opts 的 short-id 是文本；provider
 * header 的值是列表、ws/http headers 的值是文本。
 * 拿不准标量形态的（up/down 可为数字或 "100 Mbps"、
 * expected-status 可为 "204"/"200-299"）一律给文本。
 */
private fun defaultValueForKey(
    key: String,
    parentKey: String? = null,
    sectionKey: String? = null,
): JVal {
    // 父键/分区相关的形态优先于通用推断
    when {
        // global 的 tls 是证书对象，节点/listener 里的 tls 是布尔
        sectionKey == "global" && parentKey == null && key == "tls" ->
            return JObj()
        // geox-url 的 geoip/geosite 是下载地址文本，
        // fallback-filter 的 geoip 是布尔
        parentKey == "geox-url" -> return JStr("")
        parentKey == "http-opts" && key == "path" -> return JArr()
        parentKey == "h2-opts" && key == "host" -> return JArr()
        parentKey == "header" -> return JArr()
        parentKey == "reality-config" && (key == "short-id" || key == "server-names") ->
            return JArr()
        key == "ports" && parentKey in listOf("HTTP", "TLS", "QUIC", "http", "tls", "quic") ->
            return JArr()
        // 对象列表先种一条空对象，条目里才能继续快捷添加字段；
        // 空数组会被当字符串列表编辑、加不了对象条目。
        key == "users" || key == "proxy-name" ->
            return JArr().apply { items.add(JObj()) }
        key == "expected-status" -> return JStr("204")
        key == "timeout" -> return JNum("5000")
    }
    return when (key) {
        "enable", "lazy", "udp", "tls", "ipv6", "allow-lan", "unified-delay",
        "tcp-concurrent", "use-hosts", "use-system-hosts", "respect-rules",
        "force-dns-mapping", "parse-pure-ip", "override-destination",
        "skip-cert-verify", "disable-keep-alive", "include-all",
        "include-all-proxies", "include-all-providers", "disable-udp",
        "hidden", "tfo", "mptcp", "prefer-h3", "h3", "inbound-tfo",
        "inbound-mptcp", "geodata-mode", "geo-auto-update",
        "auto-route", "auto-detect-interface", "strict-route",
        "endpoint-independent-nat", "store-selected", "store-fake-ip",
        "write-to-system", "allow-private-network",
        "direct-nameserver-follow-policy", "geoip", "fallback-lazy-query",
        "udp-over-tcp", "disable-sni", "reduce-rtt", "mux", "keep-alive",
        "v2ray-http-upgrade", "v2ray-http-upgrade-fast-open" ->
            JBool(key == "enable" || key == "geoip")
        "mixed-port", "port", "socks-port", "redir-port", "tproxy-port",
        "interval", "tolerance", "keep-alive-interval", "keep-alive-idle",
        "size-limit", "max-failed-times", "alterId", "routing-mark",
        "max-early-data", "hop-interval", "geo-update-interval",
        "cache-max-size", "mtu", "udp-timeout" -> JNum("0")
        "proxies", "use", "nameserver", "fallback", "default-nameserver",
        "proxy-server-nameserver", "direct-nameserver", "fake-ip-filter",
        "force-domain", "skip-domain", "skip-src-address",
        "skip-dst-address", "alpn", "users", "payload", "override-expr",
        "geosite", "ipcidr", "domain",
        "lan-allowed-ips", "lan-disallowed-ips", "authentication",
        "skip-auth-prefixes", "dns-hijack", "inet4-address",
        "inet6-address", "route-address", "route-exclude-address",
        "allow-origins" -> JArr()
        "health-check", "sniff", "nameserver-policy",
        "proxy-server-nameserver-policy", "override", "header", "headers",
        "ws-opts", "grpc-opts", "reality-opts", "plugin-opts", "http-opts",
        "h2-opts", "xhttp-opts", "fallback-filter", "reality-config",
        "HTTP", "TLS", "QUIC",
        "tun", "profile", "ntp", "hosts", "geox-url",
        "external-controller-cors" -> JObj()
        else -> JStr("")
    }
}

/**
 * 新增任意键行：键名 + 类型选择，目录表单与通用表单共用，
 * 任意键入口始终保留（目录外字段也能手动加）。
 */
@Composable
private fun AddAnyKeyRow(obj: JObj, bump: () -> Unit) {
    val context = LocalContext.current
    var newKeyText by remember(obj) { mutableStateOf("") }
    var newKeyType by remember(obj) { mutableStateOf("文本") }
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

/**
 * 对象字段表单：常用字段排前加粗，其余保持原文顺序；每字段按值
 * 类型给真控件（开关/数字/文本/列表/嵌套对象），可删键、可新增键。
 * 显示顺序不改草稿本身的键序。[objKey] 是本对象在配置里的父键名
 * （分区/条目根为 null），决定嵌套快捷添加清单与默认值形态；
 * 任意深度都显示缺失常用字段的快捷添加。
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
    objKey: String? = null,
    // 所在分区（global 的 tls 是证书对象、节点里的 tls 是布尔，
    // 回退表单快捷添加靠它区分默认值形态）
    sectionKey: String? = null,
) {
    // tick 变化即重读草稿（草稿是可变结构，靠 tick 触发重组）
    @Suppress("UNUSED_EXPRESSION") tick
    val orderedKeys = remember(tick, obj) {
        val present = obj.keys()
        commonKeys.filter { it in present } + present.filter { it !in commonKeys }
    }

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
                            keyName = keyName,
                            sectionKey = sectionKey,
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

        // 常用但缺失的字段：快捷添加（真写入草稿，嵌套层同样显示）
        val missingCommon = commonKeys.filter { !obj.has(it) }
        if (missingCommon.isNotEmpty()) {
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
                                    obj.set(k, defaultValueForKey(k, objKey, sectionKey))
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

        AddAnyKeyRow(obj = obj, bump = bump)
    }
}

/**
 * 单个值的控件，按类型分发；[onReplace] 用于类型变化（null 改文本等）。
 * [keyName] 是本值在父对象里的键名（列表条目沿用列表的键名），
 * 嵌套对象据此取常用字段清单（见 nestedCommonKeys）。
 */
@Composable
private fun ValueEditor(
    value: JVal,
    tick: Int,
    bump: () -> Unit,
    depth: Int,
    onReplace: (JVal) -> Unit,
    onTextChanged: ((old: String, new: String) -> Unit)? = null,
    keyName: String? = null,
    sectionKey: String? = null,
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
                GenericListEditor(
                    arr = value, tick = tick, bump = bump, depth = depth,
                    keyName = keyName,
                )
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
                commonKeys = nestedCommonKeys(keyName, sectionKey),
                depth = depth + 1,
                onNameRenamed = null, objKey = keyName,
                sectionKey = sectionKey,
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

/**
 * 非字符串列表（对象/混合）：逐项递归编辑，可增删。
 * [keyName] 是列表本身的键名，条目对象据此取常用字段清单
 * （users 条目的 username/password、payload 条目的代理字段等）。
 */
@Composable
private fun GenericListEditor(
    arr: JArr,
    tick: Int,
    bump: () -> Unit,
    depth: Int,
    keyName: String? = null,
) {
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
                            keyName = keyName,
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

// ---------------------------------------------------------------- 目录表单渲染
//
// 仿别家 App 的逐字段卡片：中文名大字 + key 小字 + 说明小字，
// 右侧值胶囊/开关。未设置显示「未设置」（bool3 显示
// 「默认（不覆写）」），点选才写入草稿；已设置可清除删键回默认。

/** 选项弹窗：中文 label + value/desc 小字，当前项打勾，可选清除行。 */
@Composable
private fun CatOptionDialog(
    title: String,
    options: List<CatOption>,
    currentValue: String?,
    allowClear: Boolean,
    clearLabel: String = "清除（恢复未设置）",
    onPick: (CatOption) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                options.forEach { opt ->
                    val selected = opt.value == currentValue
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .background(
                                if (selected) SoftColor.copy(alpha = 0.7f)
                                else Color.Transparent
                            )
                            .clickable { onPick(opt) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                opt.label, fontSize = 15.sp,
                                fontWeight = if (selected) FontWeight.Bold
                                else FontWeight.Normal,
                                color = TextMain,
                            )
                            val sub = listOf(opt.value, opt.desc)
                                .filter { it.isNotBlank() && it != opt.label }
                                .joinToString(" · ")
                            if (sub.isNotBlank()) {
                                Text(sub, fontSize = 12.sp, color = TextSub)
                            }
                        }
                        if (selected) {
                            Text(
                                "✓", fontSize = 16.sp, color = TealDark,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
                if (allowClear) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .clickable { onClear() }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Text(clearLabel, fontSize = 15.sp, color = Color(0xFFC62828))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = TextSub) }
        },
    )
}

/** 文本/数字输入弹窗：确定才写草稿，数字校验不过不写。 */
@Composable
private fun CatTextDialog(
    title: String,
    initial: String,
    isNumber: Boolean,
    placeholder: String = "",
    allowClear: Boolean = false,
    confirmLabel: String = "确定",
    onConfirm: (String) -> Unit,
    onClear: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    val valid = !isNumber || text.trim().let {
        it.isNotBlank() && (it.toLongOrNull() != null || it.toDoubleOrNull() != null)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = text, onValueChange = { text = it },
                    placeholder = if (placeholder.isNotBlank()) {
                        { Text(placeholder) }
                    } else null,
                    singleLine = !text.contains('\n'),
                    isError = !valid,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (isNumber) KeyboardType.Number
                        else KeyboardType.Text,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!valid) {
                    Text(
                        "不是有效数字", fontSize = 12.sp, color = Color(0xFFC62828),
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                if (allowClear) {
                    TextButton(onClick = onClear) {
                        Text("清除（恢复未设置）", color = Color(0xFFC62828))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = { onConfirm(if (isNumber) text.trim() else text) },
            ) { Text(confirmLabel, color = TealDark, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = TextSub) }
        },
    )
}

/**
 * 按目录分组渲染一个对象的字段卡片。[lockedType] 时 type 显示为
 * 锁定协议卡（已有代理条目不可改协议）；目录外键进「其他字段」；
 * 底部保留任意新增键入口。
 */
@Composable
private fun CatalogObjFields(
    obj: JObj,
    groups: List<CatGroup>,
    tick: Int,
    bump: () -> Unit,
    catalog: FieldCatalog,
    sectionKey: String?,
    lockedType: Boolean = false,
    protectName: Boolean = false,
    onNameRenamed: ((String, String) -> Unit)? = null,
    pushFrame: (CatFrame) -> Unit,
) {
    @Suppress("UNUSED_EXPRESSION") tick
    val context = LocalContext.current
    var query by remember(obj) { mutableStateOf("") }
    var dialogField by remember(obj) { mutableStateOf<CatField?>(null) }
    var expandedKey by remember(obj) { mutableStateOf<String?>(null) }

    val catalogKeys = remember(groups) {
        groups.flatMap { it.fields }.map { it.key }.toSet()
    }
    val typeValue = obj.str("type")
    val showLockedType = lockedType && typeValue.isNotBlank()
    val totalFields = groups.sumOf { it.fields.size }
    val q = query.trim()

    fun setValue(field: CatField, newVal: JVal) {
        val oldName = if (field.key == "name") obj.str("name") else ""
        obj.set(field.key, newVal)
        if (field.key == "name" && onNameRenamed != null) {
            val newName = (newVal as? JStr)?.value ?: ""
            if (oldName.isNotBlank() && newName.isNotBlank() && oldName != newName) {
                onNameRenamed(oldName, newName)
            }
        }
        bump()
    }

    fun clearValue(field: CatField) {
        obj.remove(field.key)
        bump()
    }

    /** 容器字段点进子页：未设置先建空容器，空着返回由 cleanup 删键。 */
    fun openContainer(field: CatField) {
        val existing = obj.get(field.key)
        val wasNew = existing == null
        fun cleanup(container: JVal): (() -> Unit)? = if (!wasNew) null else {
            {
                val empty = when (container) {
                    is JObj -> container.entries.isEmpty()
                    is JArr -> container.items.isEmpty()
                    else -> false
                }
                if (empty && obj.get(field.key) === container) {
                    obj.remove(field.key)
                    bump()
                }
            }
        }
        when (field.type) {
            "object", "map" -> {
                if (existing != null && existing !is JObj) {
                    // 目录形态与原文不一致：走通用子页看原文，不覆盖
                    pushFrame(CatGenericFrame(field.label, existing, field.key))
                    return
                }
                val sub = existing ?: JObj().also { obj.set(field.key, it) }
                if (field.type == "object") {
                    pushFrame(
                        CatObjFrame(
                            field.label, sub, field.groups, sectionKey,
                            cleanupIfEmpty = cleanup(sub),
                        )
                    )
                } else {
                    pushFrame(
                        CatMapFrame(
                            field.label, sub, field, sectionKey,
                            cleanupIfEmpty = cleanup(sub),
                        )
                    )
                }
            }
            "list", "payload" -> {
                if (existing != null && existing !is JArr) {
                    pushFrame(CatGenericFrame(field.label, existing, field.key))
                    return
                }
                val arr = existing ?: JArr().also { obj.set(field.key, it) }
                if (field.type == "payload") {
                    pushFrame(
                        CatPayloadFrame(
                            field.label, arr, sectionKey,
                            fieldKey = field.key,
                            cleanupIfEmpty = cleanup(arr),
                        )
                    )
                } else {
                    pushFrame(
                        CatListFrame(
                            field.label, arr, field,
                            sectionKey = sectionKey,
                            cleanupIfEmpty = cleanup(arr),
                        )
                    )
                }
            }
            else -> Unit
        }
    }

    fun onFieldTap(field: CatField) {
        when (field.type) {
            "bool3", "bool", "select", "text", "number" -> dialogField = field
            "list", "object", "map", "payload" -> openContainer(field)
            else -> {
                // 目录给了不认识的 type：有值走通用编辑，没值按文本填
                val existing = obj.get(field.key)
                when (existing) {
                    is JObj, is JArr ->
                        pushFrame(CatGenericFrame(field.label, existing, field.key))
                    null -> dialogField = field.copyType("text")
                    else -> expandedKey = if (expandedKey == field.key) null else field.key
                }
            }
        }
    }

    // ---- 弹窗（bool3/bool/select 选项、text/number 输入）----
    dialogField?.let { field ->
        val current = obj.get(field.key)
        val clearable = current != null && !(protectName && field.key == "name")
        when (field.type) {
            "bool3" -> CatOptionDialog(
                title = field.label,
                options = listOf(
                    CatOption("__default__", "默认（不覆写）", "删除该键，跟随默认"),
                    CatOption("true", "开启"),
                    CatOption("false", "关闭"),
                ),
                currentValue = when (current) {
                    is JBool -> current.value.toString()
                    null -> "__default__"
                    else -> scalarText(current)
                },
                allowClear = false,
                onPick = { opt ->
                    if (opt.value == "__default__") clearValue(field)
                    else setValue(field, JBool(opt.value == "true"))
                    dialogField = null
                },
                onClear = {},
                onDismiss = { dialogField = null },
            )
            "bool" -> CatOptionDialog(
                title = field.label,
                options = listOf(
                    CatOption("true", "开启"),
                    CatOption("false", "关闭"),
                ),
                currentValue = (current as? JBool)?.value?.toString(),
                allowClear = clearable,
                onPick = { opt ->
                    setValue(field, JBool(opt.value == "true"))
                    dialogField = null
                },
                onClear = { clearValue(field); dialogField = null },
                onDismiss = { dialogField = null },
            )
            "select" -> if (field.options.isEmpty()) {
                CatTextDialog(
                    title = field.label,
                    initial = scalarText(current),
                    isNumber = false,
                    placeholder = field.placeholder,
                    allowClear = clearable,
                    onConfirm = { setValue(field, JStr(it)); dialogField = null },
                    onClear = { clearValue(field); dialogField = null },
                    onDismiss = { dialogField = null },
                )
            } else {
                CatOptionDialog(
                    title = field.label,
                    options = field.options,
                    currentValue = scalarText(current).ifBlank { null },
                    allowClear = clearable,
                    onPick = { opt ->
                        // 原值是数字/布尔时保持原类型写回
                        val newVal: JVal = when {
                            // version 等全数字选项按数字写（内核要 int）
                            field.options.all {
                                it.value.toDoubleOrNull() != null
                            } -> JNum(opt.value)
                            current is JNum && opt.value.toDoubleOrNull() != null ->
                                JNum(opt.value)
                            current is JBool && opt.value in listOf("true", "false") ->
                                JBool(opt.value == "true")
                            else -> JStr(opt.value)
                        }
                        setValue(field, newVal)
                        dialogField = null
                    },
                    onClear = { clearValue(field); dialogField = null },
                    onDismiss = { dialogField = null },
                )
            }
            else -> CatTextDialog(
                title = field.label,
                initial = scalarText(current),
                isNumber = field.type == "number",
                placeholder = field.placeholder,
                allowClear = clearable,
                onConfirm = { raw ->
                    if (field.key == "name" && raw.isBlank()) {
                        Toast.makeText(context, "名称不能为空", Toast.LENGTH_SHORT).show()
                        return@CatTextDialog
                    }
                    setValue(
                        field,
                        if (field.type == "number") JNum(raw) else JStr(raw),
                    )
                    dialogField = null
                },
                onClear = { clearValue(field); dialogField = null },
                onDismiss = { dialogField = null },
            )
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (totalFields > 12) {
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                placeholder = { Text("搜索字段（中文名 / key）…") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (showLockedType) {
            WhiteCard(contentPadding = 14.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "协议", fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold, color = TextMain,
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "type", fontSize = 11.sp, color = TextSub,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                        Text(
                            "协议在新建时选定，已有条目不可改；换协议请新建条目",
                            fontSize = 12.sp, color = TextSub,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                        // 协议级标注（未实现/受限集）必须看得见，不留假开关装活。
                        val protoDesc = catalog.protocolDesc(typeValue)
                        if (protoDesc.isNotBlank()) {
                            Text(
                                protoDesc,
                                fontSize = 12.sp, color = TextSub,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Box(
                        Modifier.clip(RoundedCornerShape(50)).background(SoftColor)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            "${catalog.protocolLabel(typeValue)}（$typeValue）",
                            fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            color = TealDark, maxLines = 1,
                        )
                    }
                }
            }
        }

        var anyShown = false
        groups.forEach { group ->
            val fields = group.fields.filter { field ->
                if (showLockedType && field.key == "type") return@filter false
                q.isBlank() || field.label.contains(q, ignoreCase = true) ||
                    field.key.contains(q, ignoreCase = true) ||
                    field.desc.contains(q, ignoreCase = true)
            }
            if (fields.isEmpty()) return@forEach
            anyShown = true
            if (group.title.isNotBlank()) {
                Text(
                    group.title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    color = TextSub,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                )
            }
            fields.forEach { field ->
                key(field.key) {
                    val value = obj.get(field.key)
                    val isSet = value != null
                    val clearable = isSet && !(protectName && field.key == "name")
                    WhiteCard(
                        modifier = Modifier.clickable { onFieldTap(field) },
                        contentPadding = 14.dp,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        field.label, fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = TextMain,
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        field.key, fontSize = 11.sp, color = TextSub,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (field.desc.isNotBlank()) {
                                    Text(
                                        field.desc, fontSize = 12.sp, color = TextSub,
                                        modifier = Modifier.padding(top = 2.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            if (field.type == "bool" && value is JBool) {
                                WebSwitch(checked = value.value) {
                                    value.value = it
                                    bump()
                                }
                            } else {
                                Box(
                                    Modifier.widthIn(max = 170.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(
                                            if (isSet) SoftColor
                                            else BorderColor.copy(alpha = 0.35f)
                                        )
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        when {
                                            isSet -> catValueSummary(field, value)
                                            field.type == "bool3" -> "默认（不覆写）"
                                            else -> "未设置"
                                        },
                                        fontSize = 13.sp,
                                        fontWeight = if (isSet) FontWeight.SemiBold
                                        else FontWeight.Normal,
                                        color = if (isSet) TealDark else TextSub,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(Modifier.width(4.dp))
                                LineIcon("chev", TextSub, 15.dp)
                            }
                            if (clearable) {
                                Spacer(Modifier.width(2.dp))
                                Box(
                                    Modifier.size(30.dp).clip(RoundedCornerShape(50))
                                        .clickable { clearValue(field) },
                                    contentAlignment = Alignment.Center,
                                ) { FormIcon("x", TextSub, 14.dp) }
                            }
                        }
                        if (expandedKey == field.key && value != null) {
                            Spacer(Modifier.height(10.dp))
                            ValueEditor(
                                value = value, tick = tick, bump = bump, depth = 0,
                                keyName = field.key,
                                onReplace = { newVal -> setValue(field, newVal) },
                            )
                        }
                    }
                }
            }
        }
        if (!anyShown && q.isNotBlank()) {
            Text("没有匹配「$q」的字段。", fontSize = 13.sp, color = TextSub)
        }

        // 目录外未知键：保留原文，可编辑可删，不丢
        val unknownKeys = obj.keys().filter { k ->
            k !in catalogKeys && !(showLockedType && k == "type") &&
                (q.isBlank() || k.contains(q, ignoreCase = true))
        }
        if (unknownKeys.isNotEmpty()) {
            Text(
                "其他字段", fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                color = TextSub,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp),
            )
            Text(
                "目录外字段，保留原文，可编辑可删",
                fontSize = 12.sp, color = TextSub,
                modifier = Modifier.padding(start = 4.dp),
            )
            unknownKeys.forEach { k ->
                key("unknown-$k") {
                    val value = obj.get(k)
                    if (value != null) {
                    val isContainer = value is JObj || value is JArr
                    WhiteCard(
                        modifier = Modifier.clickable {
                            if (isContainer) {
                                pushFrame(CatGenericFrame(k, value, k))
                            } else {
                                expandedKey = if (expandedKey == "u:$k") null else "u:$k"
                            }
                        },
                        contentPadding = 14.dp,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    k, fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold, color = TextMain,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    genericValueSummary(value),
                                    fontSize = 12.sp, color = TextSub,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            LineIcon("chev", TextSub, 15.dp)
                            if (!(protectName && k == "name")) {
                                Spacer(Modifier.width(2.dp))
                                Box(
                                    Modifier.size(30.dp).clip(RoundedCornerShape(50))
                                        .clickable {
                                            obj.remove(k)
                                            bump()
                                        },
                                    contentAlignment = Alignment.Center,
                                ) { FormIcon("x", TextSub, 14.dp) }
                            }
                        }
                        if (expandedKey == "u:$k" && !isContainer) {
                            Spacer(Modifier.height(10.dp))
                            ValueEditor(
                                value = value, tick = tick, bump = bump, depth = 0,
                                keyName = k,
                                onReplace = { newVal ->
                                    obj.set(k, newVal)
                                    bump()
                                },
                            )
                        }
                    }
                    }
                }
            }
        }

        WhiteCard(contentPadding = 14.dp) {
            AddAnyKeyRow(obj = obj, bump = bump)
        }
    }
}

/** 目录字段换 type 的小帮手（未知 type 未设置时按文本填）。 */
private fun CatField.copyType(newType: String): CatField =
    CatField(key, label, desc, newType, options, groups, itemType, placeholder)

/**
 * list 字段子页内容：带 options 多选勾选；对象条目列表进嵌套
 * 分组页；数字列表按数字写；其余字符串列表复用 StringListEditor
 * （含搜索）。混合形态走通用列表编辑，不丢数据。
 */
@Composable
private fun CatalogListEditor(
    arr: JArr,
    field: CatField?,
    tick: Int,
    bump: () -> Unit,
    sectionKey: String?,
    pushFrame: (CatFrame) -> Unit,
) {
    @Suppress("UNUSED_EXPRESSION") tick
    val context = LocalContext.current
    val options = field?.options ?: emptyList()
    val groups = field?.groups ?: emptyList()
    val allObjects = arr.items.isNotEmpty() && arr.items.all { it is JObj }
    val mixed = arr.items.isNotEmpty() && !allObjects &&
        arr.items.any { it is JObj || it is JArr }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        when {
            options.isNotEmpty() && !mixed -> {
                val chosen = arr.items.mapNotNull { (it as? JStr)?.value }.toSet()
                options.forEach { opt ->
                    val on = opt.value in chosen
                    WhiteCard(
                        modifier = Modifier.clickable {
                            if (on) {
                                arr.items.removeAll {
                                    (it as? JStr)?.value == opt.value
                                }
                            } else {
                                arr.items.add(JStr(opt.value))
                            }
                            bump()
                        },
                        contentPadding = 14.dp,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    opt.label, fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold, color = TextMain,
                                )
                                val sub = listOf(opt.value, opt.desc)
                                    .filter { it.isNotBlank() && it != opt.label }
                                    .joinToString(" · ")
                                if (sub.isNotBlank()) {
                                    Text(sub, fontSize = 12.sp, color = TextSub)
                                }
                            }
                            Text(
                                if (on) "✓" else "○", fontSize = 17.sp,
                                color = if (on) TealDark else TextSub,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
                // 选项外的自定义条目保留可改可删
                val custom = arr.items.mapIndexed { i, v -> i to v }
                    .filter { (_, v) ->
                        v !is JStr || options.none { it.value == v.value }
                    }
                if (custom.isNotEmpty()) {
                    Text(
                        "自定义条目", fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold, color = TextSub,
                        modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                    )
                    WhiteCard(contentPadding = 14.dp) {
                        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            custom.forEach { (index, item) ->
                                key(index, item) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.weight(1f)) {
                                            ValueEditor(
                                                value = item, tick = tick, bump = bump,
                                                depth = 0, keyName = field?.key,
                                                onReplace = { newVal ->
                                                    arr.items[index] = newVal
                                                    bump()
                                                },
                                            )
                                        }
                                        Spacer(Modifier.width(4.dp))
                                        Box(
                                            Modifier.size(32.dp)
                                                .clip(RoundedCornerShape(50))
                                                .clickable {
                                                    arr.items.removeAt(index)
                                                    bump()
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) { FormIcon("x", TextSub, 15.dp) }
                                    }
                                }
                            }
                        }
                    }
                }
                WhiteCard(contentPadding = 14.dp) {
                    var newItem by remember(arr) { mutableStateOf("") }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = newItem, onValueChange = { newItem = it },
                            placeholder = { Text("新增自定义一条") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        TextButton(
                            enabled = newItem.trim().isNotBlank(),
                            onClick = {
                                arr.items.add(JStr(newItem.trim()))
                                newItem = ""
                                bump()
                            },
                        ) {
                            Text(
                                "添加", color = TealDark,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
            groups.isNotEmpty() || allObjects -> {
                if (mixed) {
                    WhiteCard(contentPadding = 14.dp) {
                        GenericListEditor(
                            arr = arr, tick = tick, bump = bump, depth = 0,
                            keyName = field?.key,
                        )
                    }
                } else {
                    if (arr.items.isEmpty()) {
                        WhiteCard(contentPadding = 14.dp) {
                            Text("暂无条目，点下方新增。", fontSize = 13.sp, color = TextSub)
                        }
                    }
                    arr.items.forEachIndexed { index, item ->
                        val entry = item as? JObj ?: return@forEachIndexed
                        key(index, item) {
                            WhiteCard(
                                modifier = Modifier.clickable {
                                    pushFrame(
                                        CatObjFrame(
                                            entry.str("name")
                                                .ifBlank { "条目 ${index + 1}" },
                                            entry, groups, sectionKey,
                                            protectName = entry.has("name"),
                                        )
                                    )
                                },
                                contentPadding = 14.dp,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            entry.str("name")
                                                .ifBlank { "条目 ${index + 1}" },
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = TextMain, maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            genericValueSummary(entry),
                                            fontSize = 12.sp, color = TextSub,
                                        )
                                    }
                                    EntryRowActions(
                                        canUp = index > 0,
                                        canDown = index < arr.items.size - 1,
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
                                        onDelete = {
                                            arr.items.removeAt(index)
                                            bump()
                                        },
                                    )
                                }
                            }
                        }
                    }
                    Box(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(50))
                            .background(Teal)
                            .clickable {
                                val entry = JObj()
                                arr.items.add(entry)
                                bump()
                                pushFrame(
                                    CatObjFrame(
                                        "新条目", entry, groups, sectionKey,
                                        cleanupIfEmpty = {
                                            if (entry.entries.isEmpty()) {
                                                arr.items.remove(entry)
                                                bump()
                                            }
                                        },
                                    )
                                )
                            }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "+ 新增条目", fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold, color = Color.White,
                        )
                    }
                }
            }
            field?.itemType == "number" || arr.items.any { it is JNum || it is JBool } -> {
                WhiteCard(contentPadding = 14.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        if (arr.items.isEmpty()) {
                            Text("空列表", fontSize = 12.sp, color = TextSub)
                        }
                        arr.items.forEachIndexed { index, item ->
                            key(index, item) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (item is JBool) {
                                        Text(
                                            "条目 ${index + 1}", fontSize = 13.sp,
                                            color = TextMain,
                                            modifier = Modifier.weight(1f),
                                        )
                                        WebSwitch(checked = item.value) {
                                            item.value = it
                                            bump()
                                        }
                                    } else {
                                        var text by remember(item) {
                                            mutableStateOf(scalarText(item))
                                        }
                                        val valid = text.trim().let {
                                            it.toLongOrNull() != null ||
                                                it.toDoubleOrNull() != null
                                        }
                                        OutlinedTextField(
                                            value = text,
                                            onValueChange = { v ->
                                                text = v
                                                val t = v.trim()
                                                if (t.toLongOrNull() != null ||
                                                    t.toDoubleOrNull() != null
                                                ) {
                                                    arr.items[index] = JNum(t)
                                                    bump()
                                                }
                                            },
                                            singleLine = true,
                                            isError = !valid,
                                            keyboardOptions = KeyboardOptions(
                                                keyboardType = KeyboardType.Number,
                                            ),
                                            modifier = Modifier.weight(1f),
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
                        var newItem by remember(arr) { mutableStateOf("") }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = newItem, onValueChange = { newItem = it },
                                placeholder = { Text("新增一个数字") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Number,
                                ),
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(8.dp))
                            TextButton(
                                enabled = newItem.trim().isNotBlank(),
                                onClick = {
                                    val t = newItem.trim()
                                    if (t.toLongOrNull() == null &&
                                        t.toDoubleOrNull() == null
                                    ) {
                                        Toast.makeText(
                                            context, "不是有效数字",
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                        return@TextButton
                                    }
                                    arr.items.add(JNum(t))
                                    newItem = ""
                                    bump()
                                },
                            ) {
                                Text(
                                    "添加", color = TealDark,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }
            else -> WhiteCard(contentPadding = 14.dp) {
                StringListEditor(arr = arr, tick = tick, bump = bump)
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

/**
 * map 字段子页内容：键值行，值按实际形态编辑（标量弹窗、
 * 字符串列表/对象进子页），可新增键、改键名、删键。
 * 目录 field 带 groups 时值对象按嵌套分组渲染。
 */
@Composable
private fun CatalogMapEditor(
    obj: JObj,
    field: CatField?,
    tick: Int,
    bump: () -> Unit,
    sectionKey: String?,
    pushFrame: (CatFrame) -> Unit,
) {
    @Suppress("UNUSED_EXPRESSION") tick
    val context = LocalContext.current
    var editKey by remember(obj) { mutableStateOf<String?>(null) }
    var renameKey by remember(obj) { mutableStateOf<String?>(null) }
    var showAdd by remember(obj) { mutableStateOf(false) }
    val valueGroups = field?.groups ?: emptyList()

    fun openValue(k: String) {
        when (val v = obj.get(k)) {
            is JObj -> pushFrame(CatObjFrame(k, v, valueGroups, sectionKey))
            is JArr -> if (v.items.all { it is JStr }) {
                pushFrame(CatListFrame(k, v, null, sectionKey))
            } else {
                pushFrame(CatGenericFrame(k, v, k))
            }
            null -> Unit
            else -> editKey = k
        }
    }

    editKey?.let { k ->
        val v = obj.get(k)
        when (v) {
            is JBool -> CatOptionDialog(
                title = k,
                options = listOf(CatOption("true", "开启"), CatOption("false", "关闭")),
                currentValue = v.value.toString(),
                allowClear = false,
                onPick = { opt ->
                    v.value = opt.value == "true"
                    bump()
                    editKey = null
                },
                onClear = {},
                onDismiss = { editKey = null },
            )
            JNull -> CatOptionDialog(
                title = k,
                options = listOf(
                    CatOption("text", "改为文本"),
                    CatOption("list", "改为字符串列表"),
                    CatOption("object", "改为对象"),
                ),
                currentValue = null,
                allowClear = false,
                onPick = { opt ->
                    obj.set(
                        k, when (opt.value) {
                            "list" -> JArr()
                            "object" -> JObj()
                            else -> JStr("")
                        }
                    )
                    bump()
                    editKey = null
                    if (opt.value != "text") openValue(k)
                },
                onClear = {},
                onDismiss = { editKey = null },
            )
            else -> CatTextDialog(
                title = k,
                initial = scalarText(v),
                isNumber = v is JNum,
                onConfirm = { raw ->
                    obj.set(k, if (v is JNum) JNum(raw) else JStr(raw))
                    bump()
                    editKey = null
                },
                onDismiss = { editKey = null },
            )
        }
    }

    renameKey?.let { k ->
        CatTextDialog(
            title = "改键名",
            initial = k,
            isNumber = false,
            confirmLabel = "改名",
            onConfirm = { raw ->
                val newKey = raw.trim()
                when {
                    newKey.isBlank() -> Toast.makeText(
                        context, "键名不能为空", Toast.LENGTH_SHORT,
                    ).show()
                    newKey != k && obj.has(newKey) -> Toast.makeText(
                        context, "已存在键「$newKey」", Toast.LENGTH_SHORT,
                    ).show()
                    else -> {
                        obj.renameKey(k, newKey)
                        bump()
                        renameKey = null
                    }
                }
            },
            onDismiss = { renameKey = null },
        )
    }

    if (showAdd) {
        var newKey by remember { mutableStateOf("") }
        var newType by remember {
            mutableStateOf(if (valueGroups.isNotEmpty()) "对象" else "文本")
        }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("新增键值") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newKey, onValueChange = { newKey = it },
                        label = { Text("键名") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        listOf("文本", "数字", "开关", "字符串列表", "对象").forEach { t ->
                            val on = t == newType
                            Box(
                                Modifier.clip(RoundedCornerShape(50))
                                    .background(
                                        if (on) SoftColor
                                        else BorderColor.copy(alpha = 0.35f)
                                    )
                                    .clickable { newType = t }
                                    .padding(horizontal = 11.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    t, fontSize = 12.sp,
                                    color = if (on) TealDark else TextSub,
                                    fontWeight = if (on) FontWeight.SemiBold
                                    else FontWeight.Normal,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = newKey.trim().isNotBlank(),
                    onClick = {
                        val k = newKey.trim()
                        if (obj.has(k)) {
                            Toast.makeText(
                                context, "已存在键「$k」", Toast.LENGTH_SHORT,
                            ).show()
                            return@TextButton
                        }
                        obj.set(
                            k, when (newType) {
                                "数字" -> JNum("0")
                                "开关" -> JBool(false)
                                "字符串列表" -> JArr()
                                "对象" -> JObj()
                                else -> JStr("")
                            }
                        )
                        showAdd = false
                        bump()
                        if (newType == "字符串列表" || newType == "对象") openValue(k)
                        else editKey = k
                    },
                ) { Text("添加", color = TealDark, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { showAdd = false }) {
                    Text("取消", color = TextSub)
                }
            },
        )
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (obj.entries.isEmpty()) {
            WhiteCard(contentPadding = 14.dp) {
                Text("暂无键值，点下方新增。", fontSize = 13.sp, color = TextSub)
            }
        }
        obj.keys().forEach { k ->
            key(k) {
                val v = obj.get(k)
                if (v != null) {
                WhiteCard(
                    modifier = Modifier.clickable { openValue(k) },
                    contentPadding = 14.dp,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                k, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                                color = TextMain, fontFamily = FontFamily.Monospace,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                genericValueSummary(v), fontSize = 12.sp,
                                color = TextSub, maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Box(
                            Modifier.size(32.dp).clip(RoundedCornerShape(50))
                                .clickable { renameKey = k },
                            contentAlignment = Alignment.Center,
                        ) { LineIcon("edit", TextSub, 15.dp) }
                        Box(
                            Modifier.size(32.dp).clip(RoundedCornerShape(50))
                                .clickable {
                                    obj.remove(k)
                                    bump()
                                },
                            contentAlignment = Alignment.Center,
                        ) { FormIcon("x", TextSub, 14.dp) }
                    }
                }
                }
            }
        }
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(Teal)
                .clickable { showAdd = true }
                .padding(vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "+ 新增键值", fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold, color = Color.White,
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

/**
 * payload 子页内容：proxy-providers 的 payload 是节点列表，条目进
 * proxies 协议表单（新建选协议、已有锁定）；rule-providers 的
 * payload 是规则字符串列表。形态对不上走通用编辑不丢数据。
 */
@Composable
private fun CatalogPayloadEditor(
    arr: JArr,
    sectionKey: String?,
    fieldKey: String,
    catalog: FieldCatalog,
    tick: Int,
    bump: () -> Unit,
    pushFrame: (CatFrame) -> Unit,
    modifier: Modifier = Modifier,
) {
    @Suppress("UNUSED_EXPRESSION") tick
    val allStrings = arr.items.all { it is JStr }
    val allObjects = arr.items.all { it is JObj }
    when {
        // wireguard peers 等非 provider payload：对象列表通用编辑，
        // 不是代理节点，不套协议表单
        !(sectionKey == "proxy-providers" && fieldKey == "payload") &&
            !(sectionKey == "rule-providers" && allStrings) -> Column(modifier) {
            Box(Modifier.weight(1f)) {
                CatalogListEditor(
                    arr = arr, field = null, tick = tick, bump = bump,
                    sectionKey = sectionKey, pushFrame = pushFrame,
                )
            }
        }
        sectionKey == "rule-providers" && allStrings -> Column(
            modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            WhiteCard(contentPadding = 14.dp) {
                StringListEditor(arr = arr, tick = tick, bump = bump)
            }
            Spacer(Modifier.height(8.dp))
        }
        allObjects && sectionKey != "rule-providers" -> {
            val proxiesMeta = SECTION_METAS.first { it.key == "proxies" }
            EntryListEditor(
                meta = proxiesMeta, arr = arr, tick = tick, bump = bump,
                onOpenEntry = { index ->
                    val entry = arr.items.getOrNull(index) as? JObj
                    if (entry != null) {
                        val type = entry.str("type")
                        pushFrame(
                            CatObjFrame(
                                entry.str("name").ifBlank { "节点 ${index + 1}" },
                                entry, catalog.proxyGroups(type), "proxies",
                                lockedType = type.isNotBlank(),
                                protectName = true,
                            )
                        )
                    }
                },
                protocolOptions = catalog.protocolOptions().takeIf { it.isNotEmpty() },
                modifier = modifier,
            )
        }
        else -> Column(
            modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            NoticeBox(
                listOf("payload 内容形态与预期不一致，已用通用编辑，原文不会丢。"),
                danger = false,
            )
            WhiteCard(contentPadding = 14.dp) {
                GenericListEditor(
                    arr = arr, tick = tick, bump = bump, depth = 0,
                    keyName = "payload",
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** 目录子页（object/list/map/payload/通用容器），顶栏保存全程保留。 */
@Composable
private fun CatFramePage(
    frame: CatFrame,
    meta: SectionMeta,
    catalog: FieldCatalog,
    tick: Int,
    bump: () -> Unit,
    dirty: Boolean,
    saveErrors: List<String>,
    pushFrame: (CatFrame) -> Unit,
    onBack: () -> Unit,
    saveButton: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 8.dp)) {
        EditorTopBar(
            title = frame.title,
            subtitle = "${meta.title} · 草稿${if (dirty) "（未保存）" else ""}",
            onBack = onBack,
        ) { saveButton() }
        if (saveErrors.isNotEmpty()) {
            NoticeBox(saveErrors, danger = true)
            Spacer(Modifier.height(10.dp))
        }
        when (frame) {
            is CatObjFrame -> Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CatalogObjFields(
                    obj = frame.obj, groups = frame.groups, tick = tick,
                    bump = bump, catalog = catalog,
                    sectionKey = frame.sectionKey,
                    lockedType = frame.lockedType,
                    protectName = frame.protectName,
                    onNameRenamed = frame.onNameRenamed,
                    pushFrame = pushFrame,
                )
                Spacer(Modifier.height(8.dp))
            }
            is CatListFrame -> Box(Modifier.weight(1f)) {
                CatalogListEditor(
                    arr = frame.arr, field = frame.field, tick = tick,
                    bump = bump, sectionKey = frame.sectionKey ?: meta.key,
                    pushFrame = pushFrame,
                )
            }
            is CatMapFrame -> Box(Modifier.weight(1f)) {
                CatalogMapEditor(
                    obj = frame.obj, field = frame.field, tick = tick,
                    bump = bump, sectionKey = frame.sectionKey,
                    pushFrame = pushFrame,
                )
            }
            is CatPayloadFrame -> CatalogPayloadEditor(
                arr = frame.arr, sectionKey = frame.sectionKey,
                fieldKey = frame.fieldKey,
                catalog = catalog, tick = tick, bump = bump,
                pushFrame = pushFrame, modifier = Modifier.weight(1f),
            )
            is CatGenericFrame -> Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                WhiteCard(contentPadding = 14.dp) {
                    ValueEditor(
                        value = frame.value, tick = tick, bump = bump, depth = 0,
                        keyName = frame.keyName,
                        onReplace = { bump() },
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

// ---------------------------------------------------------------- 条目列表

/** 条目一行摘要（普通条目，url 照常显示）。 */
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
    /** 目录给的类型/协议选项：非空时新增条目 type 改中文选择。 */
    protocolOptions: List<CatOption>? = null,
) {
    @Suppress("UNUSED_EXPRESSION") tick
    val context = LocalContext.current
    var query by remember(arr) { mutableStateOf("") }
    var showAdd by remember { mutableStateOf(false) }
    var addName by remember { mutableStateOf("") }
    var addType by remember { mutableStateOf("") }
    var showTypePicker by remember { mutableStateOf(false) }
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
                    if (protocolOptions != null) {
                        // 新建时选协议/类型（中文名），已有条目不可改
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                                .background(SoftColor.copy(alpha = 0.55f))
                                .clickable { showTypePicker = true }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    if (meta.key == "proxies") "协议" else "类型",
                                    fontSize = 12.sp, color = TextSub,
                                )
                                val chosen = protocolOptions
                                    .firstOrNull { it.value == addType }
                                Text(
                                    chosen?.let { "${it.label}（${it.value}）" }
                                        ?: if (meta.key == "proxies") {
                                            "选择协议"
                                        } else {
                                            "选择类型"
                                        },
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (chosen != null) TextMain else TextSub,
                                )
                            }
                            LineIcon("chevDown", TextSub, 16.dp)
                        }
                    } else {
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
                    }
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

    if (showTypePicker && protocolOptions != null) {
        CatOptionDialog(
            title = if (meta.key == "proxies") "选择协议" else "选择类型",
            options = protocolOptions,
            currentValue = addType.ifBlank { null },
            allowClear = false,
            onPick = { opt ->
                addType = opt.value
                showTypePicker = false
            },
            onClear = {},
            onDismiss = { showTypePicker = false },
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
    /** 目录给的类型选项：非空时新增条目 type 改中文选择。 */
    typeOptions: List<CatOption>? = null,
    /** 规则目录（sub-rules 条目编辑用）。 */
    ruleSection: CatSection? = null,
) {
    @Suppress("UNUSED_EXPRESSION") tick
    val context = LocalContext.current
    var query by remember(obj) { mutableStateOf("") }
    var showAdd by remember { mutableStateOf(false) }
    var addName by remember { mutableStateOf("") }
    var addType by remember { mutableStateOf("") }
    var addUrl by remember { mutableStateOf("") }
    var deletingKey by remember { mutableStateOf<String?>(null) }
    var showTypePicker by remember { mutableStateOf(false) }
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
                        if (typeOptions != null) {
                            Row(
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(SoftColor.copy(alpha = 0.55f))
                                    .clickable { showTypePicker = true }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "类型", fontSize = 12.sp, color = TextSub,
                                    )
                                    val chosen = typeOptions
                                        .firstOrNull { it.value == addType }
                                    Text(
                                        chosen?.let { "${it.label}（${it.value}）" }
                                            ?: "选择类型",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (chosen != null) TextMain
                                        else TextSub,
                                    )
                                }
                                LineIcon("chevDown", TextSub, 16.dp)
                            }
                        } else {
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
                    }
                    if (meta.key == "proxy-providers") {
                        OutlinedTextField(
                            value = addUrl, onValueChange = { addUrl = it },
                            label = { Text("订阅链接 url（填订阅链接即可）") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            "订阅直接在这里加：名称随便起，type 选 http，" +
                                "url 填订阅链接即可，默认本地直连拉取（proxy: DIRECT），没挂代理也能拉/刷新。添加后进条目页点保存写回，" +
                                "保存后按提示看配额/拉取结果。",
                            fontSize = 12.sp, color = TextSub,
                        )
                    } else {
                        Text(
                            "添加后点进条目补齐字段，保存才写回。",
                            fontSize = 12.sp, color = TextSub,
                        )
                    }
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
                        val url = addUrl.trim()
                        if (meta.key == "proxy-providers" && url.isNotEmpty() &&
                            !url.startsWith("http://") && !url.startsWith("https://")
                        ) {
                            Toast.makeText(
                                context,
                                "订阅链接仅支持 http/https 完整链接，请检查链接",
                                Toast.LENGTH_SHORT,
                            ).show()
                            return@TextButton
                        }
                        val entry = JObj()
                        entry.set("type", JStr(type))
                        if (meta.key == "proxy-providers" && url.isNotEmpty()) {
                            entry.set("url", JStr(url))
                            // 默认本地直连拉订阅，没挂代理也能拉/刷新；
                            // 条目页 proxy 字段可改回代理组。
                            entry.set("proxy", JStr("DIRECT"))
                        }
                        obj.set(name, entry)
                    }
                    showAdd = false
                    addName = ""
                    addType = ""
                    addUrl = ""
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

    if (showTypePicker && typeOptions != null) {
        CatOptionDialog(
            title = "选择类型",
            options = typeOptions,
            currentValue = addType.ifBlank { null },
            allowClear = false,
            onPick = { opt ->
                addType = opt.value
                showTypePicker = false
            },
            onClear = {},
            onDismiss = { showTypePicker = false },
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
                RulesEditor(
                    arr = subArr, tick = tick, bump = bump,
                    modifier = Modifier.weight(1f), ruleSection = ruleSection,
                )
            }
            return
        }
    }

    Column(modifier) {
        if (meta.key == "proxy-providers") {
            Text(
                "订阅直接在这里加：点「+ 新增」起个名称，url 填订阅链接即可，" +
                    "保存后按提示看配额/拉取结果。",
                fontSize = 12.sp, color = TextSub,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )
        }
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
                    .clickable {
                        if (meta.key == "proxy-providers" && addType.isBlank()) {
                            addType = "http"
                        }
                        showAdd = true
                    }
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
                        when {
                            keys.isNotEmpty() ->
                                "没有匹配「${query.trim()}」的条目。"
                            meta.key == "proxy-providers" ->
                                "暂无条目。订阅直接点「+ 新增」，url 填订阅链接即可。"
                            else -> "暂无条目，点「+ 新增」添加。"
                        },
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
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        k, fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = TextMain, maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                }
                                val summary = when {
                                    meta.kind == SectionKind.MAP_RULES ->
                                        "${(value as? JArr)?.items?.size ?: 0} 条规则"
                                    value is JObj ->
                                        entrySummary(meta, value)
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

/** 规则字符串拆解结果（类型,匹配值,目标,选项...）。 */
private class ParsedRule(
    val type: String,
    val value: String,
    val target: String,
    val options: List<String>,
)

/** 逻辑规则（AND/OR/NOT 含括号逗号）不拆结构化，走原文模式防拆坏。 */
private fun ruleIsStructured(text: String): Boolean {
    val type = text.substringBefore(',').trim().uppercase()
    return type !in listOf("AND", "OR", "NOT") && !text.contains('(')
}

private fun parseRuleParts(text: String, types: List<CatRuleType>): ParsedRule {
    val parts = text.split(',').map { it.trim() }
    val type = parts.getOrNull(0) ?: ""
    val meta = types.firstOrNull { it.value.equals(type, ignoreCase = true) }
    val needsValue = meta?.needsValue ?: true
    val needsTarget = meta?.needsTarget ?: true
    var idx = 1
    val value = if (needsValue) parts.getOrNull(idx++).orEmpty() else ""
    val target = if (needsTarget) parts.getOrNull(idx++).orEmpty() else ""
    val options = if (idx < parts.size) parts.subList(idx, parts.size)
        .filter { it.isNotBlank() } else emptyList()
    return ParsedRule(type, value, target, options)
}

private fun composeRuleText(
    meta: CatRuleType?,
    type: String,
    value: String,
    target: String,
    options: List<String>,
): String {
    val parts = mutableListOf(type.trim())
    if (meta?.needsValue != false && value.isNotBlank()) parts.add(value.trim())
    if (meta?.needsTarget != false && target.isNotBlank()) parts.add(target.trim())
    parts.addAll(options.filter { it.isNotBlank() })
    return parts.joinToString(",")
}

/**
 * 规则新增/编辑弹窗：目录类型中文选择 + 匹配值 + 目标 + 选项
 * 多选，带原文模式兜底（逻辑规则/未知形态不拆）。新增时可选
 * 加到顶部/末尾（规则顺序决定匹配优先级）。
 */
@Composable
private fun RuleEditDialog(
    initialText: String?,
    ruleSection: CatSection,
    onConfirm: (text: String, atTop: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val isAdd = initialText == null
    val parsed = remember {
        parseRuleParts(initialText ?: "", ruleSection.ruleTypes)
    }
    var structured by remember {
        mutableStateOf(initialText == null || ruleIsStructured(initialText))
    }
    var typeValue by remember {
        mutableStateOf(
            parsed.type.ifBlank { ruleSection.ruleTypes.firstOrNull()?.value ?: "" }
        )
    }
    var valueText by remember { mutableStateOf(parsed.value) }
    var targetText by remember { mutableStateOf(parsed.target) }
    var selectedOptions by remember { mutableStateOf(parsed.options.toSet()) }
    var rawText by remember { mutableStateOf(initialText ?: "") }
    var atTop by remember { mutableStateOf(false) }
    var showTypePicker by remember { mutableStateOf(false) }

    val typeMeta = ruleSection.ruleTypes
        .firstOrNull { it.value.equals(typeValue, ignoreCase = true) }
    // 选项展示顺序：目录选项在前，原文里目录外的选项保留在后
    val allOptions = ruleSection.ruleOptions +
        parsed.options.filter { o -> ruleSection.ruleOptions.none { it.value == o } }
            .map { CatOption(it, it) }
    val composed = composeRuleText(
        typeMeta, typeValue, valueText, targetText,
        allOptions.map { it.value }.filter { it in selectedOptions },
    )

    if (showTypePicker) {
        CatOptionDialog(
            title = "规则类型",
            options = ruleSection.ruleTypes.map {
                CatOption(it.value, it.label, it.desc)
            },
            currentValue = typeValue,
            allowClear = false,
            onPick = { opt ->
                typeValue = opt.value
                showTypePicker = false
            },
            onClear = {},
            onDismiss = { showTypePicker = false },
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isAdd) "新增规则" else "编辑规则") },
        text = {
            Column(
                Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    listOf(true to "结构化", false to "原文").forEach { (mode, label) ->
                        val on = structured == mode
                        Box(
                            Modifier.clip(RoundedCornerShape(50))
                                .background(
                                    if (on) SoftColor
                                    else BorderColor.copy(alpha = 0.35f)
                                )
                                .clickable {
                                    if (mode && rawText.isNotBlank() &&
                                        ruleIsStructured(rawText)
                                    ) {
                                        val p = parseRuleParts(
                                            rawText, ruleSection.ruleTypes,
                                        )
                                        typeValue = p.type
                                        valueText = p.value
                                        targetText = p.target
                                        selectedOptions = p.options.toSet()
                                    }
                                    if (!mode) rawText = composed
                                    structured = mode
                                }
                                .padding(horizontal = 13.dp, vertical = 6.dp)
                        ) {
                            Text(
                                label, fontSize = 13.sp,
                                color = if (on) TealDark else TextSub,
                                fontWeight = if (on) FontWeight.SemiBold
                                else FontWeight.Normal,
                            )
                        }
                    }
                }
                if (structured) {
                    Text(
                        "类型", fontSize = 12.sp, color = TextSub,
                    )
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                            .background(SoftColor.copy(alpha = 0.55f))
                            .clickable { showTypePicker = true }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                typeMeta?.label ?: typeValue.ifBlank { "选择类型" },
                                fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                                color = TextMain,
                            )
                            val sub = listOf(typeValue, typeMeta?.desc ?: "")
                                .filter { it.isNotBlank() }.joinToString(" · ")
                            if (sub.isNotBlank()) {
                                Text(sub, fontSize = 12.sp, color = TextSub)
                            }
                        }
                        LineIcon("chevDown", TextSub, 16.dp)
                    }
                    if (typeMeta?.needsValue != false) {
                        OutlinedTextField(
                            value = valueText, onValueChange = { valueText = it },
                            label = { Text("匹配值") },
                            placeholder = { Text("如 example.com / 192.168.0.0/16") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (typeMeta?.needsTarget != false) {
                        OutlinedTextField(
                            value = targetText, onValueChange = { targetText = it },
                            label = { Text("目标（代理组 / 节点 / DIRECT / REJECT）") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (allOptions.isNotEmpty()) {
                        Text("选项", fontSize = 12.sp, color = TextSub)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            allOptions.forEach { opt ->
                                val on = opt.value in selectedOptions
                                Row(
                                    Modifier.fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            if (on) SoftColor.copy(alpha = 0.7f)
                                            else Color.Transparent
                                        )
                                        .clickable {
                                            selectedOptions = if (on) {
                                                selectedOptions - opt.value
                                            } else {
                                                selectedOptions + opt.value
                                            }
                                        }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            opt.label, fontSize = 14.sp,
                                            color = TextMain,
                                        )
                                        val sub = listOf(opt.value, opt.desc)
                                            .filter {
                                                it.isNotBlank() && it != opt.label
                                            }
                                            .joinToString(" · ")
                                        if (sub.isNotBlank()) {
                                            Text(
                                                sub, fontSize = 12.sp, color = TextSub,
                                            )
                                        }
                                    }
                                    Text(
                                        if (on) "✓" else "○", fontSize = 16.sp,
                                        color = if (on) TealDark else TextSub,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        composed, fontSize = 12.sp, color = TextSub,
                        fontFamily = FontFamily.Monospace,
                    )
                } else {
                    OutlinedTextField(
                        value = rawText, onValueChange = { rawText = it },
                        singleLine = false,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        "格式：类型,匹配,目标[,no-resolve]，如 DOMAIN-SUFFIX,example.com,DIRECT",
                        fontSize = 12.sp, color = TextSub,
                    )
                }
                if (isAdd) {
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        listOf(false to "加到末尾", true to "加到顶部").forEach { (pos, label) ->
                            val on = atTop == pos
                            Box(
                                Modifier.clip(RoundedCornerShape(50))
                                    .background(
                                        if (on) SoftColor
                                        else BorderColor.copy(alpha = 0.35f)
                                    )
                                    .clickable { atTop = pos }
                                    .padding(horizontal = 13.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    label, fontSize = 13.sp,
                                    color = if (on) TealDark else TextSub,
                                    fontWeight = if (on) FontWeight.SemiBold
                                    else FontWeight.Normal,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (structured) {
                    when {
                        typeValue.isBlank() -> Toast.makeText(
                            context, "先选规则类型", Toast.LENGTH_SHORT,
                        ).show()
                        typeMeta?.needsValue != false && valueText.isBlank() ->
                            Toast.makeText(
                                context, "匹配值不能为空", Toast.LENGTH_SHORT,
                            ).show()
                        typeMeta?.needsTarget != false && targetText.isBlank() ->
                            Toast.makeText(
                                context, "目标不能为空", Toast.LENGTH_SHORT,
                            ).show()
                        valueText.contains(',') || targetText.contains(',') ->
                            Toast.makeText(
                                context, "匹配值/目标含逗号，请用原文模式",
                                Toast.LENGTH_SHORT,
                            ).show()
                        else -> onConfirm(composed, atTop)
                    }
                } else {
                    if (rawText.isBlank()) {
                        Toast.makeText(
                            context, "规则不能为空", Toast.LENGTH_SHORT,
                        ).show()
                    } else {
                        onConfirm(rawText.trim(), atTop)
                    }
                }
            }) {
                Text(
                    if (isAdd) "添加" else "确定",
                    color = TealDark, fontWeight = FontWeight.SemiBold,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = TextSub) }
        },
    )
}

/**
 * rules / sub-rules 条目：字符串规则列表，增删改 + 上下移 + 搜索。
 * 有目录（ruleSection）时新增/编辑走结构化弹窗（中文类型+值+
 * 目标+选项），无目录回退原文输入。
 */
@Composable
private fun RulesEditor(
    arr: JArr,
    tick: Int,
    bump: () -> Unit,
    modifier: Modifier = Modifier,
    ruleSection: CatSection? = null,
) {
    @Suppress("UNUSED_EXPRESSION") tick
    var query by remember(arr) { mutableStateOf("") }
    var newRule by remember(arr) { mutableStateOf("") }
    var editingIndex by remember { mutableStateOf<Int?>(null) }
    var editText by remember { mutableStateOf("") }
    var deletingIndex by remember { mutableStateOf<Int?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    val indexed = arr.items.mapIndexed { i, v -> i to ((v as? JStr)?.value ?: "") }
    val filtered = if (query.isBlank()) indexed
    else indexed.filter { it.second.contains(query.trim(), ignoreCase = true) }
    val searching = query.isNotBlank()

    if (showAddDialog && ruleSection != null) {
        RuleEditDialog(
            initialText = null,
            ruleSection = ruleSection,
            onConfirm = { text, atTop ->
                if (atTop) arr.items.add(0, JStr(text)) else arr.items.add(JStr(text))
                showAddDialog = false
                bump()
            },
            onDismiss = { showAddDialog = false },
        )
    }

    editingIndex?.let { idx ->
        if (ruleSection != null) {
            RuleEditDialog(
                initialText = (arr.items.getOrNull(idx) as? JStr)?.value ?: "",
                ruleSection = ruleSection,
                onConfirm = { text, _ ->
                    val item = arr.items.getOrNull(idx) as? JStr
                    if (item != null) {
                        item.value = text
                        bump()
                    }
                    editingIndex = null
                },
                onDismiss = { editingIndex = null },
            )
        } else {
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
                    TextButton(onClick = { editingIndex = null }) {
                        Text("取消", color = TextSub)
                    }
                },
            )
        }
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
                TextButton(onClick = { deletingIndex = null }) {
                    Text("取消", color = TextSub)
                }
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
        if (ruleSection != null) {
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(Teal)
                    .clickable { showAddDialog = true }
                    .padding(vertical = 11.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "+ 新增规则", fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold, color = Color.White,
                )
            }
        } else {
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
                ) {
                    Text(
                        "加到顶部", color = TealDark,
                        fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                    )
                }
                TextButton(
                    enabled = newRule.trim().isNotBlank(),
                    onClick = {
                        arr.items.add(JStr(newRule.trim()))
                        newRule = ""
                        bump()
                    },
                ) {
                    Text(
                        "加到末尾", color = TealDark,
                        fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                    )
                }
            }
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
                            .border(
                                1.dp, BorderColor.copy(alpha = 0.6f),
                                RoundedCornerShape(14.dp),
                            )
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
                        Column(Modifier.weight(1f)) {
                            Text(
                                rule, fontSize = 12.5.sp, color = TextMain,
                                fontFamily = FontFamily.Monospace,
                            )
                            val typeLabel = ruleSection?.ruleTypes?.firstOrNull {
                                it.value.equals(
                                    rule.substringBefore(',').trim(),
                                    ignoreCase = true,
                                )
                            }?.label
                            if (!typeLabel.isNullOrBlank()) {
                                Text(
                                    typeLabel, fontSize = 11.sp, color = TextSub,
                                    modifier = Modifier.padding(top = 1.dp),
                                )
                            }
                        }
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
