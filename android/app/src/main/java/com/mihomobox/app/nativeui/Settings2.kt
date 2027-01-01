package com.mihomobox.app.nativeui

import com.mihomobox.app.TakeoverModeStore

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.roundToInt

// ================================================================ 主题状态
//
// 主题存后端 /api/ui-prefs（theme_mode / accent / pure_black /
// text_scale / bg_opacity / delay_timeout），后端为准；本地 SharedPreferences
// 只作缓存，启动/进页时 syncFromBackend 拉取，修改时写本地缓存并
// PUT 后端。背景图本体不进后端（原生存文件）。
//
// 全局接线点（主代理在 NativeActivity 里接）：
//   1. onCreate 里 setContent 之前调 ThemeStore.init(this)；
//   2. setContent 里 val palette = rememberThemePalette()，
//      MaterialTheme 的 colorScheme 用 palette.primary / palette.bg /
//      palette.card / palette.text，Scaffold containerColor 用 palette.bg；
//   3. 背景图：ThemeStore.state.value.bgPath 非空时在 Scaffold 后面铺一张
//      全屏 Image（ContentScale.Crop），卡片透明度见 ThemePalette.cardAlpha；
//   4. 文本缩放：CompositionLocalProvider(LocalDensity provides
//      Density(density.density, density.fontScale * ThemeStore.textScaleFactor(prefs)))。
// 全局已接线：NativeActivity 的 LiveTheme 同步 palette，PageBg/TextMain/TextSub/
// Teal/TealDark/CardColor/SoftColor 均为动态 getter，各页改主题立即生效。

data class ThemePrefs(
    val mode: String = "light",          // auto / light / dark（旧版 THEME_MODES）
    val accentHex: String = "#00897b",   // 旧版 ACCENTS 之一
    val pureBlack: Boolean = false,
    val textScale: String = "md",        // sm / md / lg
    val bgPath: String? = null,          // 背景图本地文件路径（旧版 mihomo-bg 的 dataURL 改文件）
    val bgOpacity: Int = 78,             // 20..100，旧版 mihomo-bg-opacity，默认 78
    val bgVersion: Int = 0,              // 背景图变更计数，强制重读同一路径文件（不落盘）
)

data class ThemePalette(
    val dark: Boolean,
    val bg: Color,
    val card: Color,
    val text: Color,
    val sub: Color,
    val border: Color,
    val primary: Color,
    val primarySoft: Color,
    val cardAlpha: Float,
)

object ThemeStore {
    private const val PREFS_NAME = "mihomo_native_ui"
    private var prefs: android.content.SharedPreferences? = null

    private val _state = MutableStateFlow(ThemePrefs())
    val state: StateFlow<ThemePrefs> = _state.asStateFlow()

    /** 幂等初始化：从 SharedPreferences 读入。NativeActivity 接线时在 setContent 前调。 */
    fun init(context: Context) {
        if (prefs != null) return
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = sp
        val mode = sp.getString("mihomo-theme-mode", "light") ?: "light"
        _state.value = ThemePrefs(
            mode = if (mode in listOf("auto", "light", "dark")) mode else "light",
            accentHex = sp.getString("mihomo-accent", "#00897b") ?: "#00897b",
            pureBlack = sp.getBoolean("mihomo-pure-black", false),
            textScale = sp.getString("mihomo-text-scale", "md") ?: "md",
            bgPath = sp.getString("mihomo-bg-path", null)?.takeIf { File(it).exists() },
            bgOpacity = sp.getInt("mihomo-bg-opacity", 78).coerceIn(20, 100),
        )
    }

    private fun persist(block: android.content.SharedPreferences.Editor.() -> Unit) {
        prefs?.edit()?.apply(block)?.apply()
    }

    // ---- 主题存储（/api/ui-prefs）：后端为准，本地仅缓存 ----
    private var lastUiPrefsSyncMs = 0L
    private var bgOpacityPushJob: kotlinx.coroutines.Job? = null

    private fun pushUiPrefs(patch: JSONObject) {
        AppScope.launch {
            try {
                Api.request("PUT", "/api/ui-prefs", patch)
            } catch (e: Exception) {
                // 写后端失败保留本地缓存，下次 sync 时后端已有值仍为准
            }
        }
    }

    /**
     * 从后端拉共享偏好覆盖本地缓存；后端缺的键用本地值种子写入
     * （首次迁移：哪边先启动哪边的现有设置成为共享值）。
     * 5 秒内不重复拉（rememberThemePalette 每页都会触发），force 跳过节流。
     */
    suspend fun syncFromBackend(force: Boolean = false) {
        val now = System.currentTimeMillis()
        synchronized(this) {
            if (!force && now - lastUiPrefsSyncMs < 5_000) return
            lastUiPrefsSyncMs = now
        }
        try {
            val remote = Api.request("GET", "/api/ui-prefs")
            val seed = JSONObject()
            var next = _state.value
            val mode = remote.optString("theme_mode", "")
            if (mode in listOf("auto", "light", "dark")) {
                next = next.copy(mode = mode)
            } else {
                seed.put("theme_mode", next.mode)
            }
            val accent = remote.optString("accent", "")
            if (Regex("^#[0-9a-fA-F]{6}$").matches(accent)) {
                next = next.copy(accentHex = accent)
            } else {
                seed.put("accent", next.accentHex)
            }
            if (remote.opt("pure_black") is Boolean) {
                next = next.copy(pureBlack = remote.optBoolean("pure_black"))
            } else {
                seed.put("pure_black", next.pureBlack)
            }
            val scale = remote.optString("text_scale", "")
            if (scale in listOf("sm", "md", "lg")) {
                next = next.copy(textScale = scale)
            } else {
                seed.put("text_scale", next.textScale)
            }
            if (bgOpacityPushJob?.isActive == true) {
                // 本地滑杆防抖写后端在途，不用旧后端值打回
            } else if (remote.opt("bg_opacity") is Number) {
                next = next.copy(
                    bgOpacity = remote.optDouble("bg_opacity").roundToInt().coerceIn(20, 100)
                )
            } else {
                seed.put("bg_opacity", next.bgOpacity)
            }
            if (remote.opt("delay_timeout") is Number) {
                val ms = remote.optDouble("delay_timeout").roundToInt().coerceIn(1000, 15000)
                persist { putInt("mihomo-delay-timeout", ms) }
            } else {
                seed.put("delay_timeout", delayTimeoutMs())
            }
            _state.value = next
            persist {
                putString("mihomo-theme-mode", next.mode)
                putString("mihomo-accent", next.accentHex)
                putBoolean("mihomo-pure-black", next.pureBlack)
                putString("mihomo-text-scale", next.textScale)
                putInt("mihomo-bg-opacity", next.bgOpacity)
            }
            if (seed.length() > 0) {
                Api.request("PUT", "/api/ui-prefs", seed)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // 后端不可达时用本地缓存，不打扰页面
        }
    }

    fun setMode(mode: String) {
        _state.update { it.copy(mode = mode) }
        persist { putString("mihomo-theme-mode", mode) }
        pushUiPrefs(JSONObject().put("theme_mode", mode))
    }

    fun setAccent(hex: String) {
        _state.update { it.copy(accentHex = hex) }
        persist { putString("mihomo-accent", hex) }
        pushUiPrefs(JSONObject().put("accent", hex))
    }

    fun setPureBlack(on: Boolean) {
        _state.update { it.copy(pureBlack = on) }
        persist { putBoolean("mihomo-pure-black", on) }
        pushUiPrefs(JSONObject().put("pure_black", on))
    }

    fun setTextScale(scale: String) {
        _state.update { it.copy(textScale = scale) }
        persist { putString("mihomo-text-scale", scale) }
        pushUiPrefs(JSONObject().put("text_scale", scale))
    }

    fun setBgOpacity(opacity: Int) {
        val v = opacity.coerceIn(20, 100)
        _state.update { it.copy(bgOpacity = v) }
        persist { putInt("mihomo-bg-opacity", v) }
        // 滑杆连续触发，防抖 400ms 再写后端，避免请求洪水
        bgOpacityPushJob?.cancel()
        bgOpacityPushJob = AppScope.launch {
            delay(400)
            try {
                Api.request("PUT", "/api/ui-prefs", JSONObject().put("bg_opacity", v))
            } catch (e: Exception) {
                // 同 pushUiPrefs：失败保留本地缓存
            }
        }
    }

    fun setBgPath(path: String?) {
        _state.update { it.copy(bgPath = path, bgVersion = it.bgVersion + 1) }
        persist {
            if (path == null) remove("mihomo-bg-path") else putString("mihomo-bg-path", path)
        }
    }

    /** 延迟测试超时（后端 ui-prefs delay_timeout 为准，本地缓存同名键，默认 5000ms）。 */
    fun delayTimeoutMs(): Int = prefs?.getInt("mihomo-delay-timeout", 5000) ?: 5000

    fun setDelayTimeoutMs(ms: Int) {
        persist { putInt("mihomo-delay-timeout", ms) }
        pushUiPrefs(JSONObject().put("delay_timeout", ms))
    }

    /** 代理页排序（旧版 proxyView.sort：default/lat-asc/lat-desc/name）。 */
    fun proxySort(): String =
        prefs?.getString("mihomo-proxy-sort", "default") ?: "default"

    fun setProxySort(sort: String) {
        persist { putString("mihomo-proxy-sort", sort) }
    }

    /** 代理页视图设置（风格/布局/尺寸/图标样式），key 见 Pages.kt。 */
    fun proxyView(key: String, def: String): String =
        prefs?.getString("mihomo-proxy-$key", def) ?: def

    fun setProxyView(key: String, value: String) {
        persist { putString("mihomo-proxy-$key", value) }
    }

    /** 代理页隐藏超时代理。 */
    fun proxyHideTimeout(): Boolean =
        prefs?.getBoolean("mihomo-proxy-hide-timeout", false) ?: false

    fun setProxyHideTimeout(on: Boolean) {
        persist { putBoolean("mihomo-proxy-hide-timeout", on) }
    }

    fun resolvedDark(p: ThemePrefs, systemDark: Boolean): Boolean = when (p.mode) {
        "auto" -> systemDark
        "dark" -> true
        else -> false
    }

    /** 旧版 TEXT_SCALES：sm 0.92 / md 1 / lg 1.08。 */
    fun textScaleFactor(p: ThemePrefs): Float = when (p.textScale) {
        "sm" -> 0.92f
        "lg" -> 1.08f
        else -> 1f
    }

    fun palette(p: ThemePrefs, systemDark: Boolean): ThemePalette {
        val dark = resolvedDark(p, systemDark)
        val accent = try {
            Color(android.graphics.Color.parseColor(p.accentHex))
        } catch (e: Exception) {
            Color(0xFF00897B)
        }
        // 与旧版 applyAccent 一致：深色下主色向白色提亮 42% 保对比度。
        val primary = if (dark) lerp(accent, Color.White, 0.42f) else accent
        // 与 旧版界面一致：无背景图卡片实色；有背景图时半透明毛玻璃，
        // alpha = opacity/100 * 0.55。
        val cardAlpha = if (p.bgPath != null) {
            (p.bgOpacity / 100f * 0.55f).coerceIn(0.15f, 0.55f)
        } else {
            1f
        }
        return if (dark) {
            ThemePalette(
                dark = true,
                bg = if (p.pureBlack) Color.Black else Color(0xFF0E1513),
                card = if (p.pureBlack) Color(0xFF0C110F) else Color(0xFF141D1A),
                text = Color(0xFFDCE5E2),
                sub = Color(0xFF93A39F),
                border = Color(0xFF2A3833),
                primary = primary,
                primarySoft = accent.copy(alpha = 0.20f),
                cardAlpha = cardAlpha,
            )
        } else {
            ThemePalette(
                dark = false,
                bg = Color(0xFFF4F8F6),
                card = Color.White,
                text = Color(0xFF171D1B),
                sub = Color(0xFF5F6E69),
                border = Color(0xFFE3EBE7),
                primary = primary,
                primarySoft = Color(0xFFD3F0EA),
                cardAlpha = cardAlpha,
            )
        }
    }
}

/** 当前主题配色（自动初始化并跟随 ThemeStore 变化）。全局接线时 NativeActivity 也用它。 */
@Composable
fun rememberThemePalette(): ThemePalette {
    val context = LocalContext.current
    remember { ThemeStore.init(context) }
    // 进页拉一次后端主题（5 秒节流在 ThemeStore 内）
    LaunchedEffect(Unit) { ThemeStore.syncFromBackend() }
    val prefs by ThemeStore.state.collectAsState()
    val systemDark = isSystemInDarkTheme()
    return remember(prefs, systemDark) { ThemeStore.palette(prefs, systemDark) }
}

// ================================================================ 通用小组件

private fun toast(context: Context, msg: String, long: Boolean = false) {
    if (msg.isBlank()) return // 协程取消的 friendlyError 为空串，静默
    Toast.makeText(context, msg, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
}

/** 内嵌展开标记：S2Card 在设置手风琴里不再画自己的卡框，内容直接铺在组卡里。 */
private val LocalS2Embedded = compositionLocalOf { false }

/** 子页骨架：顶部返回+标题，背景色/背景图跟随主题（文本缩放由全局 ThemedRoot 做），内容纵向滚动。
 *  embedded=true（设置页手风琴展开区）：不生成新框——无背景/页头/内层卡/固定高内滚窗格，
 *  内容按自然高度直接展开在组卡里，跟着设置页整页一起滚动。 */
@Composable
private fun S2Page(
    title: String,
    onBack: () -> Unit,
    embedded: Boolean = false,
    content: @Composable ColumnScope.(ThemePalette) -> Unit,
) {
    val context = LocalContext.current
    remember { ThemeStore.init(context) }
    val prefs by ThemeStore.state.collectAsState()
    val palette = rememberThemePalette()
    if (embedded) {
        // 直接展开在设置组卡里：自然高度、无框、无内层滚动
        CompositionLocalProvider(LocalS2Embedded provides true) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                content(palette)
            }
        }
        return
    }
    // 文本缩放由全局 ThemedRoot 统一做，这里不再二次缩放。
    val bgBitmap = remember(prefs.bgPath, prefs.bgVersion) {
        val path = prefs.bgPath
        if (path == null) {
            null
        } else {
            try {
                BitmapFactory.decodeFile(path)?.asImageBitmap()
            } catch (e: Exception) {
                null
            }
        }
    }
    Box(Modifier.fillMaxSize().background(palette.bg)) {
        if (bgBitmap != null) {
            Image(
                bitmap = bgBitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(Modifier.fillMaxSize().background(palette.bg.copy(alpha = 0.08f)))
        }
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // 返回键与 旧版 .round-btn / 原生选项页一致：38dp 圆形
                Box(
                    Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(palette.primarySoft.copy(alpha = 0.55f))
                        .clickable { onBack() },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("‹", fontSize = 20.sp, color = palette.text, maxLines = 1)
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    title,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            content(palette)
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** 主题版白卡：浅色即白卡 20dp，深色/背景图时按 palette 变化。
 *  内嵌展开时不画卡：内容直接铺在设置组卡里，不再套一层框。 */
@Composable
private fun S2Card(p: ThemePalette, content: @Composable ColumnScope.() -> Unit) {
    if (LocalS2Embedded.current) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 2.dp)) {
            content()
        }
        return
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = p.card.copy(alpha = p.cardAlpha)),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (p.dark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.55f),
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(Modifier.padding(18.dp)) { content() }
    }
}

@Composable
private fun SectionTitle(p: ThemePalette, text: String) {
    Text(text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.text, maxLines = 1)
}

@Composable
private fun NoteText(p: ThemePalette, text: String) {
    Text(text, fontSize = 13.sp, color = p.sub)
}

@Composable
private fun Segmented(
    p: ThemePalette,
    options: List<Pair<String, String>>,
    selected: String?,
    enabled: Boolean = true,
    onSelect: (String) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(50))
            .background(p.border.copy(alpha = 0.55f))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { (value, label) ->
            val on = value == selected
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(50))
                    .background(if (on) p.primary else Color.Transparent)
                    .clickable(enabled = enabled && !on) { onSelect(value) }
                    .padding(vertical = 8.dp, horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    fontSize = 14.sp,
                    color = if (on) Color.White else p.sub,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun SwitchRow(
    p: ThemePalette,
    title: String,
    checked: Boolean,
    enabled: Boolean = true,
    desc: String? = null,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (desc != null) {
                Text(desc, fontSize = 12.sp, color = p.sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = p.primary,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = p.border,
                uncheckedBorderColor = p.border,
            ),
        )
    }
}

@Composable
private fun ValueRow(
    p: ThemePalette,
    title: String,
    value: String,
    enabled: Boolean = true,
    desc: String? = null,
    onClick: (() -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier.clip(RoundedCornerShape(10.dp)).clickable(enabled = enabled) { onClick() }
                } else {
                    Modifier
                }
            )
            .padding(vertical = 10.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = p.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (desc != null) {
                Text(desc, fontSize = 12.sp, color = p.sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Text(value, color = p.sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (onClick != null) {
            Text(" ›", color = p.sub, maxLines = 1)
        }
    }
}

@Composable
private fun S2TextField(
    p: ThemePalette,
    label: String,
    value: String,
    onChange: (String) -> Unit,
    minLines: Int = 1,
    keyboardType: KeyboardType = KeyboardType.Text,
    placeholder: String? = null,
) {
    Column {
        Text(label, fontSize = 13.sp, color = p.sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            modifier = Modifier.fillMaxWidth(),
            minLines = minLines,
            singleLine = minLines == 1,
            placeholder = placeholder?.let { { Text(it, color = p.sub) } },
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = p.text,
                unfocusedTextColor = p.text,
                focusedBorderColor = p.primary,
                unfocusedBorderColor = p.border,
                cursorColor = p.primary,
                focusedContainerColor = p.card.copy(alpha = p.cardAlpha),
                unfocusedContainerColor = p.card.copy(alpha = p.cardAlpha),
            ),
        )
    }
}

@Composable
private fun PrimaryButton(
    p: ThemePalette,
    text: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(
            containerColor = p.primary,
            contentColor = Color.White,
            disabledContainerColor = p.primary.copy(alpha = 0.4f),
            disabledContentColor = Color.White,
        ),
    ) {
        Text(text, maxLines = 1)
    }
}

/** 单行输入弹窗（端口 / 延迟超时等，旧版用 prompt）。 */
@Composable
private fun InputDialog(
    p: ThemePalette,
    title: String,
    label: String,
    initial: String,
    keyboardType: KeyboardType = KeyboardType.Number,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.card.copy(alpha = 0.92f),
        titleContentColor = p.text,
        textContentColor = p.text,
        title = { Text(title) },
        text = {
            S2TextField(p, label, text, { text = it }, keyboardType = keyboardType)
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text) }) { Text("保存", color = p.primary) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = p.sub) }
        },
    )
}

// ================================================================ 内核设置页
// 运行参数（旧版 renderParams）/ DNS 设置 / 域名嗅探（旧版 renderKernelPanel），

private data class ParamsState(
    val mixedPort: Int?,
    val socksPort: Int?,
    val httpPort: Int?,
    val allowLan: Boolean,
    val ipv6: Boolean,
    val logLevel: String,
    val tunEnable: Boolean,
)

private fun parseParams(overview: JSONObject?): ParamsState? {
    val cfg = overview?.optJSONObject("configs") ?: return null
    fun port(key: String): Int? =
        if (cfg.has(key) && !cfg.isNull(key)) cfg.optInt(key) else null
    val tun = cfg.optJSONObject("tun")
    return ParamsState(
        mixedPort = port("mixed-port"),
        socksPort = port("socks-port"),
        httpPort = port("port"),
        allowLan = cfg.optBoolean("allow-lan"),
        ipv6 = cfg.optBoolean("ipv6"),
        logLevel = cfg.optString("log-level", "").ifBlank { "—" },
        tunEnable = tun?.optBoolean("enable") == true,
    )
}

private fun JSONArray?.toStringList(): List<String> {
    if (this == null) return emptyList()
    return (0 until length()).map { optString(it) }
}

@Composable
fun KernelSettingsPage(state: AppState, onBack: () -> Unit, initialTab: String = "params", embedded: Boolean = false) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(initialTab) } // params / dns / sniffer（旧版 toolsTab 同名）
    var busy by remember { mutableStateOf<String?>(null) }

    // ---- 运行参数（来自 overview.configs，旧版 renderParams 同源）
    var params by remember { mutableStateOf<ParamsState?>(null) }
    LaunchedEffect(state.overview) {
        // 跟随 overview 更新（重启/外界改动后不显示旧值）；
        // 本页保存中不打回乐观值。
        if (busy == null) parseParams(state.overview)?.let { params = it }
    }
    var delayTimeout by remember { mutableStateOf(5000) }
    // 延迟测试地址（旧版界面 同款）：空=内置 http://1.1.1.1/generate_204
    var delayProbeUrl by remember { mutableStateOf("") }
    var showDelayUrlDialog by remember { mutableStateOf(false) }
    var portDialog by remember { mutableStateOf<Pair<String, String>?>(null) } // key to 标题
    var showLogLevel by remember { mutableStateOf(false) }
    var showDelayDialog by remember { mutableStateOf(false) }
    var showResetParams by remember { mutableStateOf(false) }
    // TUN 栈（mips/system/mixed）：主页不再显示，移运行参数，接管为 TUN 时生效
    var tunStackType by remember { mutableStateOf<String?>(null) }
    var showTunStack by remember { mutableStateOf(false) }
    // 接管方式（tun/ebpf/tproxy）：主页已删，移运行参数，切换重启内核
    var takeoverMode by remember { mutableStateOf<String?>(null) }
    var showTakeover by remember { mutableStateOf(false) }

    // ---- DNS / 嗅探（GET /api/kernel-settings；保存按 tab 只提交本页字段，后端合并保存）
    var ksBase by remember { mutableStateOf<JSONObject?>(null) }
    var ksError by remember { mutableStateOf<String?>(null) }
    var dnsEnable by remember { mutableStateOf(false) }
    var dnsMode by remember { mutableStateOf("fake-ip") }
    var fakeRange4 by remember { mutableStateOf("") }
    var fakeRange6 by remember { mutableStateOf("") }
    var nameserver by remember { mutableStateOf("") }
    var fallback by remember { mutableStateOf("") }
    var fakeFilter by remember { mutableStateOf("") }
    var policyText by remember { mutableStateOf("") }
    var respectRules by remember { mutableStateOf(false) }
    var snEnable by remember { mutableStateOf(false) }
    var snOverride by remember { mutableStateOf(false) }
    var snTls by remember { mutableStateOf(false) }
    var snHttp by remember { mutableStateOf(false) }
    var snQuic by remember { mutableStateOf(false) }
    // 双标志：哪页保存过哪页为 true；旧后端只有 configured 时两页都按它回填。
    var dnsConfigured by remember { mutableStateOf(false) }
    var snifferConfigured by remember { mutableStateOf(false) }

    fun fillKernelFields(ks: JSONObject) {
        dnsEnable = ks.optBoolean("dns_enable")
        dnsMode = if (ks.optString("dns_mode") == "redir-host") "redir-host" else "fake-ip"
        fakeRange4 = ks.optString("fake_ip_range", "")
        fakeRange6 = ks.optString("fake_ip_range6", "")
        nameserver = ks.optJSONArray("nameserver").toStringList().joinToString("\n")
        fallback = ks.optJSONArray("fallback").toStringList().joinToString("\n")
        fakeFilter = ks.optJSONArray("fake_ip_filter").toStringList().joinToString("\n")
        val policy = ks.optJSONObject("nameserver_policy")
        policyText = if (policy == null) {
            ""
        } else {
            val lines = mutableListOf<String>()
            val keys = policy.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = policy.opt(k)
                val srv = if (v is JSONArray) v.toStringList().joinToString(",") else (v?.toString() ?: "")
                lines.add("$k=$srv")
            }
            lines.joinToString("\n")
        }
        respectRules = ks.optBoolean("respect_rules")
        snEnable = ks.optBoolean("sniffer_enable")
        snOverride = ks.optBoolean("sniffer_override")
        snTls = ks.optBoolean("sniff_tls")
        snHttp = ks.optBoolean("sniff_http")
        snQuic = ks.optBoolean("sniff_quic")
        dnsConfigured =
            if (ks.has("dns_configured")) ks.optBoolean("dns_configured")
            else ks.optBoolean("configured")
        snifferConfigured =
            if (ks.has("sniffer_configured")) ks.optBoolean("sniffer_configured")
            else ks.optBoolean("configured")
    }

    suspend fun loadKernelSettings() {
        try {
            val ks = Api.request("GET", "/api/kernel-settings")
            ksBase = ks
            ksError = null
            fillKernelFields(ks)
        } catch (e: Exception) {
            ksError = friendlyError(e)
        }
    }

    suspend fun refreshOverviewDelayed() {
        delay(2500)
        try {
            state.overview = Api.request("GET", "/api/overview")
        } catch (e: Exception) {
            // 壳的轮询会补上
        }
    }

    LaunchedEffect(Unit) {
        ThemeStore.init(context)
        // 不 force：三段手风琴各开一次不重复拉 ui-prefs（5 秒节流）
        ThemeStore.syncFromBackend()
        delayTimeout = ThemeStore.delayTimeoutMs()
        // 按段只拉本段需要的：params 拉测速地址，dns/sniffer 拉
        // kernel-settings，避免每段都四请求齐发。
        if (initialTab == "params") {
            try {
                delayProbeUrl = Api.request("GET", "/api/delay-probe").optString("url", "")
            } catch (e: Exception) {
                // 读不到按自动显示，保存时后端会校验
            }
            try {
                val tunData = Api.request("GET", "/api/tun-stack")
                val ts = tunData.optString("tun_stack", "mips")
                tunStackType = when (ts) { "system", "gvisor" -> "system"; "mixed" -> "mixed"; else -> "mips" }
                val tk = tunData.optString("stack", "tun")
                takeoverMode = if (tk == "ebpf" || tk == "tproxy") tk else "tun"
                TakeoverModeStore.setMode(context, takeoverMode)
            } catch (e: Exception) {
                // 读不到显示 —，点选保存时后端校验；接管按本地镜像
                if (takeoverMode == null) takeoverMode = TakeoverModeStore.getMode(context)
            }
        } else {
            loadKernelSettings()
        }
    }

    // 非内嵌整页切到 dns/sniffer 段时补拉（内嵌每段独立实例已按段拉）
    LaunchedEffect(tab) {
        if (tab != "params" && ksBase == null && ksError == null) {
            loadKernelSettings()
        }
    }

    // PATCH /api/mihomo/configs {key: val}（旧版 data-cfg 同逻辑），保存后内核重启。
    fun patchConfig(key: String, value: Any, applyLocal: () -> Unit) {
        if (busy != null) return
        busy = "cfg-$key"
        scope.launch {
            try {
                Api.request("PATCH", "/api/mihomo/configs", JSONObject().put(key, value), 60_000)
                applyLocal()
                toast(context, "已保存并重启内核")
                refreshOverviewDelayed()
            } catch (e: Exception) {
                toast(context, friendlyError(e), long = true)
            } finally {
                busy = null
            }
        }
    }

    // 恢复默认：对 cfg_overrides 各键发 PATCH null，删掉覆盖、恢复跟随配置。
    fun resetParamsOverrides() {
        if (busy != null) return
        busy = "cfg-reset"
        scope.launch {
            try {
                val payload = JSONObject()
                listOf(
                    "mixed-port", "socks-port", "port",
                    "allow-lan", "ipv6", "log-level",
                ).forEach { payload.put(it, JSONObject.NULL) }
                Api.request("PATCH", "/api/mihomo/configs", payload)
                toast(context, "已恢复默认，内核已重启")
                delay(2500)
                try {
                    val ov = Api.request("GET", "/api/overview")
                    state.overview = ov
                    parseParams(ov)?.let { params = it }
                } catch (e: Exception) {
                    // 壳的轮询会补上
                }
            } catch (e: Exception) {
                toast(context, friendlyError(e), long = true)
            } finally {
                busy = null
            }
        }
    }

    fun saveKernelSettings() {
        if (ksBase == null || busy != null) return
        busy = "ks-save"
        scope.launch {
            try {
                // 按 tab 只提交本页字段 + 本页标志，后端合并保存，
                // 不再整包提交覆盖另一页（另一页未保存的编辑也不会被带上）。
                val payload = JSONObject()
                if (tab == "dns") {
                    val policy = JSONObject()
                    policyText.lines().forEach { line ->
                        val i = line.indexOf('=')
                        if (i <= 0) return@forEach
                        val k = line.substring(0, i).trim()
                        val v = line.substring(i + 1).split(",")
                            .map { it.trim() }.filter { it.isNotEmpty() }
                        if (k.isNotEmpty() && v.isNotEmpty()) policy.put(k, JSONArray(v))
                    }
                    fun lines(text: String) =
                        JSONArray(text.lines().map { it.trim() }.filter { it.isNotEmpty() })
                    payload.put("dns_enable", dnsEnable)
                    payload.put("dns_mode", dnsMode)
                    payload.put("fake_ip_range", fakeRange4.trim())
                    payload.put("fake_ip_range6", fakeRange6.trim())
                    payload.put("nameserver", lines(nameserver))
                    payload.put("fallback", lines(fallback))
                    payload.put("fake_ip_filter", lines(fakeFilter))
                    payload.put("respect_rules", respectRules)
                    payload.put("nameserver_policy", policy)
                    payload.put("dns_configured", true)
                } else {
                    payload.put("sniffer_enable", snEnable)
                    payload.put("sniffer_override", snOverride)
                    payload.put("sniff_tls", snTls)
                    payload.put("sniff_http", snHttp)
                    payload.put("sniff_quic", snQuic)
                    payload.put("sniffer_configured", true)
                }
                val res = Api.request("PUT", "/api/kernel-settings", payload, 60_000)
                // 本地合并已保存字段到 ksBase（不整页重读，避免冲掉另一页未保存的编辑）。
                val merged = JSONObject((ksBase ?: JSONObject()).toString())
                val keys = payload.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    merged.put(k, payload.opt(k))
                }
                ksBase = merged
                if (tab == "dns") dnsConfigured = true else snifferConfigured = true
                toast(context, if (res.optString("restart_error").isNotEmpty()) "已保存，但重启未生效：" + res.optString("restart_error") else if (res.optBoolean("restarted")) "已保存并重启内核" else "已保存", long = res.optString("restart_error").isNotEmpty())
                refreshOverviewDelayed()
            } catch (e: Exception) {
                toast(context, friendlyError(e), long = true)
            } finally {
                busy = null
            }
        }
    }

    fun resetKernelSettings() {
        if (busy != null) return
        busy = "ks-reset"
        scope.launch {
            try {
                // 分组恢复（同 旧版界面）：只清当前页这一组，
                // 不再 reset:true 连带清掉嗅探/选项全部内核设置
                val res = Api.request(
                    "PUT", "/api/kernel-settings",
                    JSONObject().put(
                        if (tab == "dns") "dns_configured" else "sniffer_configured", false,
                    ), 60_000,
                )
                toast(
                    context,
                    if (res.optString("restart_error").isNotEmpty()) "已恢复，但重启未生效：" + res.optString("restart_error") else if (res.optBoolean("restarted")) "已恢复跟随配置并重启内核" else "已恢复跟随配置",
                )
                loadKernelSettings()
                refreshOverviewDelayed()
            } catch (e: Exception) {
                toast(context, friendlyError(e), long = true)
            } finally {
                busy = null
            }
        }
    }

    S2Page("内核设置", onBack, embedded = embedded) { p ->
        // 内嵌时外层手风琴三行就是入口，不再重复一遍三段切换
        if (!embedded) Segmented(
            p,
            listOf("params" to "运行参数", "dns" to "DNS 设置", "sniffer" to "域名嗅探"),
            selected = tab,
            onSelect = { tab = it },
        )

        when (tab) {
            "params" -> {
                if (!embedded) SectionTitle(p, "运行参数")
                S2Card(p) {
                    val ps = params
                    if (ps == null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(color = p.primary, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(10.dp))
                            Text("正在读取运行参数…", color = p.sub)
                        }
                    } else {
                        ValueRow(p, "混合端口", ps.mixedPort?.toString() ?: "—", busy == null) {
                            portDialog = "mixed-port" to "混合端口"
                        }
                        ValueRow(p, "SOCKS 端口", ps.socksPort?.toString() ?: "—", busy == null) {
                            portDialog = "socks-port" to "SOCKS 端口"
                        }
                        ValueRow(p, "HTTP 端口", ps.httpPort?.toString() ?: "—", busy == null) {
                            portDialog = "port" to "HTTP 端口"
                        }
                        SwitchRow(p, "允许局域网", ps.allowLan, busy == null) { on ->
                            patchConfig("allow-lan", on) {
                                params = params?.copy(allowLan = on)
                            }
                        }
                        SwitchRow(p, "IPv6", ps.ipv6, busy == null) { on ->
                            patchConfig("ipv6", on) {
                                params = params?.copy(ipv6 = on)
                            }
                        }
                        ValueRow(p, "日志等级", ps.logLevel, busy == null) { showLogLevel = true }
                        ValueRow(
                            p, "接管方式",
                            when (takeoverMode) { "ebpf" -> "eBPF"; "tproxy" -> "TProxy"; "tun" -> "TUN"; else -> "—" },
                            busy == null,
                            desc = "TUN 建 VPN，eBPF/TProxy 需 root，切换重启内核",
                        ) { showTakeover = true }
                        ValueRow(
                            p, "TUN 栈", tunStackType ?: "—", busy == null,
                            desc = "接管方式为 TUN 时生效，切换重启内核",
                        ) { showTunStack = true }
                        ValueRow(p, "延迟测试超时", "$delayTimeout ms", busy == null) {
                            showDelayDialog = true
                        }
                        ValueRow(
                            p, "延迟测试地址",
                            delayProbeUrl.ifBlank { "内置" },
                            busy == null,
                            desc = if (delayProbeUrl.isBlank()) "1.1.1.1 · 不分国内外" else null,
                        ) {
                            showDelayUrlDialog = true
                        }
                    }
                }
                NoteText(p, "混合端口、开关、日志等级可修改，保存后自动重启内核。")
                Row {
                    TextButton(
                        onClick = { showResetParams = true },
                        enabled = busy == null,
                    ) {
                        Text(
                            if (busy == "cfg-reset") "恢复中…" else "恢复默认（跟随配置）",
                            color = p.primary,
                        )
                    }
                }

            }

            "dns", "sniffer" -> {
                when {
                    ksBase == null && ksError == null -> S2Card(p) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(color = p.primary, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(10.dp))
                            Text("正在读取设置…", color = p.sub)
                        }
                    }
                    ksBase == null -> S2Card(p) {
                        Text(ksError ?: "读取设置失败", color = p.sub)
                        Spacer(Modifier.height(10.dp))
                        PrimaryButton(p, "重试", enabled = busy == null) {
                            scope.launch { loadKernelSettings() }
                        }
                    }
                    tab == "dns" -> {
                        NoteText(
                            p,
                            when (ksBase?.optString("dns_source")) {
                                "app" -> "当前生效：App DNS 设置（覆盖配置 dns 段）。点「跟随配置」切回订阅配置；" +
                                    "表单里保存 DNS 也会自动切回。"
                                "override" -> "当前生效：覆写 DNS（盖住订阅配置）。在此保存将改用 App DNS 设置；" +
                                    "要跟随订阅配置需先关覆写的 dns 段。"
                                else -> "当前生效：跟随配置（订阅 dns 段原样生效）。" +
                                    "在此保存将改用 App DNS 设置覆盖配置。"
                            } + if (ksBase?.optBoolean("dns_enable_forced") == true)
                                "配置写了 enable:false，TUN 必需已强制开启内置 DNS。" else "",
                        )
                        S2Card(p) {
                            SwitchRow(p, "启用内置 DNS", dnsEnable) { dnsEnable = it }
                            if (!dnsEnable) {
                                Text(
                                    "警告：关闭内置 DNS 后，TUN 模式下 DNS 可能不通（域名解析失败）。",
                                    fontSize = 13.sp,
                                    color = Color(0xFFE5484D),
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Text("DNS 模式", fontSize = 13.sp, color = p.sub, maxLines = 1)
                            Spacer(Modifier.height(6.dp))
                            Segmented(
                                p,
                                listOf("fake-ip" to "fake-ip", "redir-host" to "redir-host"),
                                selected = dnsMode,
                            ) { dnsMode = it }
                            Spacer(Modifier.height(14.dp))
                            S2TextField(p, "Fake-IP 网段（IPv4）", fakeRange4, { fakeRange4 = it })
                            Spacer(Modifier.height(12.dp))
                            S2TextField(p, "Fake-IP 网段（IPv6）", fakeRange6, { fakeRange6 = it })
                            Spacer(Modifier.height(12.dp))
                            S2TextField(
                                p,
                                "上游 DNS（每行一个，支持 IP / tls:// / https://）",
                                nameserver,
                                { nameserver = it },
                                minLines = 3,
                            )
                            Spacer(Modifier.height(12.dp))
                            S2TextField(
                                p, "备用 DNS（失败时使用）", fallback, { fallback = it }, minLines = 2,
                            )
                            Spacer(Modifier.height(12.dp))
                            S2TextField(
                                p,
                                "不走 Fake-IP 的域名（每行一个）",
                                fakeFilter,
                                { fakeFilter = it },
                                minLines = 2,
                            )
                            Spacer(Modifier.height(12.dp))
                            S2TextField(
                                p,
                                "域名指定上游（每行：+.example.com=1.1.1.1）",
                                policyText,
                                { policyText = it },
                                minLines = 2,
                                placeholder = "+.cn=223.5.5.5",
                            )
                            Spacer(Modifier.height(6.dp))
                            SwitchRow(
                                p,
                                "DNS 查询按规则分流（respect-rules）",
                                respectRules,
                            ) { respectRules = it }
                        }
                    }
                    else -> {
                        NoteText(
                            p,
                            "对 IP 直连的连接嗅探域名，让规则和代理按域名生效。" + when (
                                ksBase?.optString("sniffer_source")
                            ) {
                                "app" -> "当前生效：App 嗅探设置。点「跟随配置」切回订阅配置；表单保存嗅探也会自动切回。"
                                "override" -> "当前生效：覆写嗅探（盖住订阅配置）。"
                                else -> "当前生效：跟随配置（订阅 sniffer 段原样生效）。"
                            },
                        )
                        S2Card(p) {
                            SwitchRow(p, "启用域名嗅探", snEnable) { snEnable = it }
                            SwitchRow(p, "嗅探结果覆盖目标地址", snOverride) { snOverride = it }
                            Spacer(Modifier.height(8.dp))
                            Text("嗅探协议", fontSize = 13.sp, color = p.sub, maxLines = 1)
                            SwitchRow(p, "TLS (443)", snTls) { snTls = it }
                            SwitchRow(p, "HTTP (80)", snHttp) { snHttp = it }
                            SwitchRow(p, "QUIC 嗅探 (443)", snQuic) { snQuic = it }
                        }
                    }
                }
                if (ksBase != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PrimaryButton(
                            p,
                            if (busy == "ks-save") "保存中…" else "保存并重启",
                            enabled = busy == null,
                        ) { saveKernelSettings() }
                        TextButton(
                            onClick = { resetKernelSettings() },
                            enabled = busy == null,
                        ) {
                            Text(if (busy == "ks-reset") "恢复中…" else "跟随配置", color = p.primary)
                        }
                    }
                }
            }
        }
    }

    // ---- 弹窗（挂在 S2Page 外，配色单独取）
    val p = rememberThemePalette()
    val portDlg = portDialog
    if (portDlg != null) {
        val (key, title) = portDlg
        val current = when (key) {
            "socks-port" -> params?.socksPort
            "port" -> params?.httpPort
            else -> params?.mixedPort
        }
        InputDialog(
            p,
            title = title,
            label = "新端口（1-65535，不能为 0，保存后重启内核）",
            initial = current?.toString() ?: "",
            onDismiss = { portDialog = null },
        ) { input ->
            portDialog = null
            val v = input.trim().toIntOrNull()
            if (v == null || v < 1 || v > 65535) {
                toast(context, "端口无效（不能为 0，需 1-65535）")
            } else {
                patchConfig(key, v) {
                    params = when (key) {
                        "socks-port" -> params?.copy(socksPort = v)
                        "port" -> params?.copy(httpPort = v)
                        else -> params?.copy(mixedPort = v)
                    }
                }
            }
        }
    }
    if (showResetParams) {
        AlertDialog(
            onDismissRequest = { showResetParams = false },
            containerColor = p.card.copy(alpha = 0.92f),
            titleContentColor = p.text,
            textContentColor = p.text,
            title = { Text("恢复默认") },
            text = {
                Text("清除混合端口、允许局域网、IPv6、日志等级等覆盖，恢复跟随配置，并重启内核？")
            },
            confirmButton = {
                TextButton(onClick = {
                    showResetParams = false
                    resetParamsOverrides()
                }) { Text("恢复默认", color = p.primary) }
            },
            dismissButton = {
                TextButton(onClick = { showResetParams = false }) {
                    Text("取消", color = p.sub)
                }
            },
        )
    }
    if (showDelayDialog) {
        InputDialog(
            p,
            title = "延迟测试超时",
            label = "超时（毫秒，1000-15000）",
            initial = delayTimeout.toString(),
            onDismiss = { showDelayDialog = false },
        ) { input ->
            showDelayDialog = false
            val v = input.trim().toIntOrNull()
            if (v == null || v < 1000 || v > 15000) {
                toast(context, "超时需在 1000-15000 毫秒之间")
            } else {
                ThemeStore.setDelayTimeoutMs(v)
                delayTimeout = v
                toast(context, "延迟测试超时已设为 $v ms")
            }
        }
    }
    if (showDelayUrlDialog) {
        InputDialog(
            p,
            title = "延迟测试地址",
            label = "留空用内置 http://1.1.1.1/generate_204",
            initial = delayProbeUrl,
            onDismiss = { showDelayUrlDialog = false },
        ) { input ->
            showDelayUrlDialog = false
            val v = input.trim()
            scope.launch {
                try {
                    val out = Api.request(
                        "PUT", "/api/delay-probe", JSONObject().put("url", v),
                    )
                    delayProbeUrl = out.optString("url", v)
                    toast(
                        context,
                        if (delayProbeUrl.isBlank()) "已恢复内置测速地址 1.1.1.1"
                        else "测速地址已设为 $delayProbeUrl",
                    )
                } catch (e: Exception) {
                    toast(context, friendlyError(e), long = true)
                }
            }
        }
    }
    if (showLogLevel) {
        AlertDialog(
            onDismissRequest = { showLogLevel = false },
            containerColor = p.card.copy(alpha = 0.92f),
            titleContentColor = p.text,
            textContentColor = p.text,
            title = { Text("日志等级") },
            text = {
                Column {
                    listOf("debug", "info", "warning", "error", "silent").forEach { lv ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (lv == params?.logLevel) p.primarySoft else Color.Transparent
                                )
                                .clickable(enabled = busy == null) {
                                    showLogLevel = false
                                    patchConfig("log-level", lv) {
                                        params = params?.copy(logLevel = lv)
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(lv, color = p.text, modifier = Modifier.weight(1f))
                            if (lv == params?.logLevel) {
                                Text("✓", color = p.primary, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showLogLevel = false }) { Text("取消", color = p.sub) }
            },
        )
    }
    if (showTunStack) {
        AlertDialog(
            onDismissRequest = { showTunStack = false },
            containerColor = p.card.copy(alpha = 0.92f),
            titleContentColor = p.text,
            textContentColor = p.text,
            title = { Text("TUN 栈") },
            text = {
                Column {
                    listOf(
                        "mips" to "TCP 走协议栈、UDP 直通",
                        "system" to "TCP 交手机内核、UDP 直通",
                        "mixed" to "TCP+UDP 都走协议栈",
                    ).forEach { (value, desc) ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (value == tunStackType) p.primarySoft else Color.Transparent
                                )
                                .clickable(enabled = busy == null) {
                                    showTunStack = false
                                    if (value != tunStackType) {
                                        busy = "tun-stack"
                                        scope.launch {
                                            try {
                                                val res = Api.request(
                                                    "PUT", "/api/tun-stack",
                                                    JSONObject().put("tun_stack", value), 60_000,
                                                )
                                                tunStackType =
                                                    res.optString("tun_stack", value).ifBlank { value }
                                                toast(
                                                    context,
                                                    if (res.optString("restart_error").isNotEmpty())
                                                        "TUN 栈已保存，但重启未生效：" + res.optString("restart_error")
                                                    else if (res.optBoolean("restarted"))
                                                        "TUN 栈已切换为 $value，内核已重启"
                                                    else "TUN 栈已切换为 $value",
                                                )
                                            } catch (e: Exception) {
                                                toast(context, friendlyError(e), long = true)
                                            } finally {
                                                busy = null
                                            }
                                        }
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(value, color = p.text)
                                Text(desc, fontSize = 12.sp, color = p.sub)
                            }
                            if (value == tunStackType) {
                                Text("✓", color = p.primary, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showTunStack = false }) { Text("取消", color = p.sub) }
            },
        )
    }
    if (showTakeover) {
        AlertDialog(
            onDismissRequest = { showTakeover = false },
            containerColor = p.card.copy(alpha = 0.92f),
            titleContentColor = p.text,
            textContentColor = p.text,
            title = { Text("接管方式") },
            text = {
                Column {
                    listOf(
                        "tun" to "TUN · 系统 VPN 接管",
                        "ebpf" to "eBPF · 需 root，不建 VPN",
                        "tproxy" to "TProxy · 需 root，不建 VPN",
                    ).forEach { (value, desc) ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (value == takeoverMode) p.primarySoft else Color.Transparent
                                )
                                .clickable(enabled = busy == null) {
                                    showTakeover = false
                                    if (value != takeoverMode) {
                                        busy = "takeover"
                                        scope.launch {
                                            try {
                                                val res = Api.request(
                                                    "PUT", "/api/tun-stack",
                                                    JSONObject().put("stack", value), 60_000,
                                                )
                                                val stack = res.optString("stack", value)
                                                takeoverMode =
                                                    if (stack == "ebpf" || stack == "tproxy") stack else "tun"
                                                TakeoverModeStore.setMode(context, takeoverMode)
                                                val label = TakeoverModeStore.label(takeoverMode)
                                                val suffix = if (takeoverMode == "tun") "" else "（需要 root）"
                                                toast(
                                                    context,
                                                    if (res.optString("restart_error").isNotEmpty())
                                                        "接管方式已切换为 $label$suffix，但重启未生效：" +
                                                            res.optString("restart_error")
                                                    else if (res.optBoolean("restarted"))
                                                        "接管方式已切换为 $label$suffix，内核已重启"
                                                    else "接管方式已切换为 $label$suffix",
                                                )
                                            } catch (e: Exception) {
                                                toast(context, friendlyError(e), long = true)
                                            } finally {
                                                busy = null
                                            }
                                        }
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    when (value) { "ebpf" -> "eBPF"; "tproxy" -> "TProxy"; else -> "TUN" },
                                    color = p.text,
                                )
                                Text(desc, fontSize = 12.sp, color = p.sub)
                            }
                            if (value == takeoverMode) {
                                Text("✓", color = p.primary, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showTakeover = false }) { Text("取消", color = p.sub) }
            },
        )
    }

}

// ================================================================ 主题页
// 旧版 renderTheme：主题模式 / 主题色彩 / 纯黑模式 / 文本缩放 / 全局背景图。

private val ACCENTS = listOf(
    "青绿" to "#00897b",
    "湖蓝" to "#2f6bff",
    "靛蓝" to "#4f46e5",
    "紫罗兰" to "#7c5cff",
    "玫红" to "#e5488f",
    "赤红" to "#e5484d",
    "暖橙" to "#f08a24",
    "翠绿" to "#22a06b",
    "石墨" to "#5b6478",
)

/** 选图后缩到宽 1080、JPEG 0.82 存本地（旧版 canvas 同参数），返回文件路径。
 *  解码走 ImageDecoder（HEIF/HEIC 等 BitmapFactory 解不了的格式也能读，且自动按 EXIF 旋转），
 *  低版本回退 BitmapFactory。 */
private suspend fun saveBgImage(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    val decoded: Bitmap = if (android.os.Build.VERSION.SDK_INT >= 28) {
        try {
            val source = android.graphics.ImageDecoder.createSource(resolver, uri)
            android.graphics.ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                var sample = 1
                while (info.size.width / (sample * 2) >= 1080) sample *= 2
                decoder.setTargetSampleSize(sample)
                decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } catch (e: Exception) {
            throw IllegalStateException("读取图片失败，换一张试试")
        }
    } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            ?: throw IllegalStateException("读取图片失败，换一张试试")
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IllegalStateException("读取图片失败，换一张试试")
        }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 1080) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        } ?: throw IllegalStateException("读取图片失败，换一张试试")
    }
    val scaled = if (decoded.width > 1080) {
        val h = (decoded.height * 1080f / decoded.width).roundToInt().coerceAtLeast(1)
        Bitmap.createScaledBitmap(decoded, 1080, h, true)
    } else {
        decoded
    }
    val file = File(context.filesDir, "native-theme-bg.jpg")
    file.outputStream().use { out ->
        if (!scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)) {
            throw IllegalStateException("图片太大，存不下")
        }
    }
    if (scaled !== decoded) decoded.recycle()
    scaled.recycle()
    file.absolutePath
}

@Composable
fun ThemePage(onBack: () -> Unit, embedded: Boolean = false) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    remember { ThemeStore.init(context) }
    val prefs by ThemeStore.state.collectAsState()
    val systemDark = isSystemInDarkTheme()
    val resolvedDark = ThemeStore.resolvedDark(prefs, systemDark)
    var bgBusy by remember { mutableStateOf(false) }

    // 系统相册选图器（免权限）；旧 OpenDocument 在部分机型上点选无反应/读不到图。
    val bgPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri == null || bgBusy) return@rememberLauncherForActivityResult
        bgBusy = true
        scope.launch {
            try {
                val path = saveBgImage(context, uri)
                ThemeStore.setBgPath(path)
                toast(context, "背景已设置")
            } catch (e: Exception) {
                toast(context, e.message ?: "图片太大，存不下", long = true)
            } finally {
                bgBusy = false
            }
        }
    }

    S2Page("主题", onBack, embedded = embedded) { p ->
        SectionTitle(p, "主题模式")
        S2Card(p) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("当前外观", color = p.text, modifier = Modifier.weight(1f), maxLines = 1)
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(p.primarySoft)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        if (resolvedDark) "深色" else "浅色",
                        fontSize = 12.sp,
                        color = p.primary,
                        maxLines = 1,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            NoteText(p, "自动：跟随系统外观在浅色和深色之间切换。")
            Spacer(Modifier.height(12.dp))
            Segmented(
                p,
                listOf("auto" to "自动", "light" to "浅色", "dark" to "深色"),
                selected = prefs.mode,
            ) { ThemeStore.setMode(it) }
        }

        SectionTitle(p, "主题色彩")
        S2Card(p) {
            val currentName = ACCENTS.firstOrNull {
                it.second.equals(prefs.accentHex, ignoreCase = true)
            }?.first ?: "自定义"
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("主题色", color = p.text, modifier = Modifier.weight(1f), maxLines = 1)
                Text(currentName, fontSize = 13.sp, color = p.sub, maxLines = 1)
            }
            Spacer(Modifier.height(14.dp))
            // 与 旧版 .swatch-grid 一致：5 列、色点 38dp、选中外圈、名 11sp
            ACCENTS.chunked(5).forEachIndexed { rowIndex, rowItems ->
                if (rowIndex > 0) Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    rowItems.forEach { (name, hex) ->
                        val on = hex.equals(prefs.accentHex, ignoreCase = true)
                        Column(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { ThemeStore.setAccent(hex) }
                                .padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(Color(android.graphics.Color.parseColor(hex)))
                                    .then(
                                        if (on) {
                                            Modifier.border(2.dp, p.primary, CircleShape)
                                        } else {
                                            Modifier
                                        }
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (on) {
                                    Text("✓", color = Color.White, fontWeight = FontWeight.Bold)
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                name,
                                fontSize = 11.sp,
                                color = if (on) p.text else p.sub,
                                fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                            )
                        }
                    }
                    // 末行不足 5 个时占位，保持列宽与首行一致
                    repeat(5 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }

        SectionTitle(p, "纯黑模式")
        S2Card(p) {
            SwitchRow(p, "纯黑背景", prefs.pureBlack) { ThemeStore.setPureBlack(it) }
            NoteText(p, "深色模式下使用纯黑背景，OLED 屏更省电。")
        }

        SectionTitle(p, "文本缩放")
        S2Card(p) {
            Segmented(
                p,
                listOf("sm" to "小", "md" to "标准", "lg" to "大"),
                selected = prefs.textScale,
            ) { ThemeStore.setTextScale(it) }
        }

        SectionTitle(p, "全局背景图")
        S2Card(p) {
            NoteText(p, "选一张图片作全局背景，卡片会变半透明。图片只存本机。")
            val bgThumb = remember(prefs.bgPath, prefs.bgVersion) {
                prefs.bgPath?.let { path ->
                    try {
                        BitmapFactory.decodeFile(path)?.asImageBitmap()
                    } catch (e: Exception) {
                        null
                    }
                }
            }
            if (bgThumb != null) {
                Spacer(Modifier.height(12.dp))
                Image(
                    bitmap = bgThumb,
                    contentDescription = "当前背景图",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                        .clip(RoundedCornerShape(14.dp)),
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton(
                    p,
                    if (bgBusy) "处理中…" else "选择图片",
                    enabled = !bgBusy,
                ) {
                    bgPicker.launch(
                        androidx.activity.result.PickVisualMediaRequest(
                            ActivityResultContracts.PickVisualMedia.ImageOnly
                        )
                    )
                }
                TextButton(
                    enabled = !bgBusy && prefs.bgPath != null,
                    onClick = {
                        prefs.bgPath?.let { path ->
                            try {
                                File(path).delete()
                            } catch (e: Exception) {
                                // 文件删不掉也不阻塞清除设置
                            }
                        }
                        ThemeStore.setBgPath(null)
                        toast(context, "背景已清除")
                    },
                ) { Text("清除背景", color = p.primary) }
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("卡片透明度", fontSize = 13.sp, color = p.sub, modifier = Modifier.weight(1f))
                Text("${prefs.bgOpacity}%", fontSize = 13.sp, color = p.sub, maxLines = 1)
            }
            Slider(
                value = prefs.bgOpacity.toFloat(),
                onValueChange = { ThemeStore.setBgOpacity(it.roundToInt()) },
                valueRange = 20f..100f,
                colors = SliderDefaults.colors(
                    thumbColor = p.primary,
                    activeTrackColor = p.primary,
                    inactiveTrackColor = p.border,
                ),
            )
        }
    }
}

// ================================================================ 关于页
// 关于页：App 版本读 PackageManager 的真实 versionName，检查更新查 GitHub releases/latest 并比版本。

private data class UpdateInfo(val tag: String, val apkUrl: String?)

/** 比较版本号（忽略 v 前缀与 -后缀后的非数字段）：a>b 返回正数，相等 0，a<b 负数。 */
private fun compareVersions(a: String, b: String): Int {
    fun parts(v: String): List<Int> =
        v.trim().removePrefix("v").removePrefix("V")
            .split('.', '-', '_', '+')
            .map { it.takeWhile { c -> c.isDigit() }.toIntOrNull() ?: 0 }
    val pa = parts(a)
    val pb = parts(b)
    for (i in 0 until maxOf(pa.size, pb.size)) {
        val d = (pa.getOrNull(i) ?: 0) - (pb.getOrNull(i) ?: 0)
        if (d != 0) return d
    }
    return 0
}

/** 与旧版一致：GET GitHub 最新 Release，找 .apk 附件的下载地址。 */
private suspend fun fetchLatestRelease(): UpdateInfo = withContext(Dispatchers.IO) {
    var conn: HttpURLConnection? = null
    try {
        conn = (URL("https://api.github.com/repos/chinalfg/MihomoProxy/releases/latest")
            .openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "MihomoProxy-Android")
        }
        val code = conn.responseCode
        if (code !in 200..299) throw IllegalStateException("检查失败（$code）")
        val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val rel = JSONObject(text)
        val assets = rel.optJSONArray("assets")
        var apkUrl: String? = null
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val a = assets.optJSONObject(i) ?: continue
                if (a.optString("name").endsWith(".apk", ignoreCase = true)) {
                    apkUrl = a.optString("browser_download_url").ifBlank { null }
                    break
                }
            }
        }
        UpdateInfo(tag = rel.optString("tag_name", ""), apkUrl = apkUrl)
    } finally {
        conn?.disconnect()
    }
}

@Composable
fun AboutPage(onBack: () -> Unit, embedded: Boolean = false) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var updateNote by remember { mutableStateOf<String?>(null) }
    var apkUrl by remember { mutableStateOf<String?>(null) }

    // App 版本读真实 versionName（overview.version 是内核版本，不用它冒充 App 版本）。
    val pkgVersion = remember {
        try {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
        } catch (e: Exception) {
            ""
        }
    }
    val version = pkgVersion

    S2Page("关于", onBack, embedded = embedded) { p ->
        S2Card(p) {
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val logo = remember {
                    try {
                        val bytes = android.util.Base64.decode(LOGO_B64, android.util.Base64.DEFAULT)
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                    } catch (e: Exception) {
                        null
                    }
                }
                if (logo != null) {
                    Image(
                        bitmap = logo,
                        contentDescription = "Mihomo Proxy",
                        contentScale = ContentScale.Crop,
                        // 与 旧版 .about-avatar 一致：104dp、圆角 28dp
                        modifier = Modifier
                            .size(104.dp)
                            .clip(RoundedCornerShape(28.dp)),
                    )
                    Spacer(Modifier.height(16.dp))
                }
                Text(
                    "Mihomo Proxy",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.text,
                    maxLines = 1,
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(p.primarySoft)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            version.ifBlank { "—" },
                            fontSize = 12.sp,
                            color = p.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(p.border.copy(alpha = 0.55f))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text("专属客户端", fontSize = 12.sp, color = p.sub, maxLines = 1)
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    "基于 Dance RS 内核的代理客户端，简单易用，开源无广告。",
                    fontSize = 14.sp,
                    color = p.sub,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(18.dp))
                PrimaryButton(
                    p,
                    if (checking) "正在检查…" else "↻ 检查更新",
                    enabled = !checking,
                ) {
                    checking = true
                    updateNote = "正在检查…"
                    apkUrl = null
                    scope.launch {
                        try {
                            val info = fetchLatestRelease()
                            if (pkgVersion.isNotBlank() && info.tag.isNotBlank() &&
                                compareVersions(pkgVersion, info.tag) >= 0
                            ) {
                                apkUrl = null
                                updateNote = "已是最新版（当前 $pkgVersion，最新 ${info.tag}）"
                            } else {
                                apkUrl = info.apkUrl
                                updateNote = "发现新版 ${info.tag}" +
                                    (if (pkgVersion.isNotBlank()) "（当前 $pkgVersion）" else "") +
                                    (if (info.apkUrl != null) "" else " · 无 APK 附件")
                            }
                        } catch (e: Exception) {
                            updateNote = e.message ?: "检查失败"
                        } finally {
                            checking = false
                        }
                    }
                }
                val note = updateNote
                if (note != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        note,
                        fontSize = 13.sp,
                        color = p.sub,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val url = apkUrl
                if (url != null) {
                    Spacer(Modifier.height(6.dp))
                    TextButton(onClick = {
                        try {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        } catch (e: Exception) {
                            toast(context, "无法打开下载链接", long = true)
                        }
                    }) { Text("下载 APK", color = p.primary) }
                }
            }
        }

        SectionTitle(p, "免责声明")
        S2Card(p) {
            val paragraphs = listOf(
                "本软件仅为本地代理内核的图形控制工具，本身不提供任何代理节点、订阅或网络服务，节点与订阅由用户自行添加和管理。项目开源，源码与更新见 GitHub：chinalfg/MihomoProxy。",
                "1. 本软件按「现状」提供，不作任何明示或暗示的担保，包括但不限于适销性、特定用途适用性及不侵权担保。",
                "2. 使用本软件所产生的全部风险由使用者自行承担。因使用或无法使用本软件导致的任何直接或间接损失（包括数据丢失、网络中断、账号或服务受限等），作者不承担责任。",
                "3. 使用者应遵守所在国家和地区的法律法规，不得将本软件用于任何违法用途。因使用者行为产生的法律责任由使用者自行承担，与作者无关。",
                "4. 本软件内置的第三方组件（Dance RS 内核等）遵循其各自的开源许可证，相关权利归原作者所有。",
                "5. 作者保留随时修改、更新或停止维护本软件的权利，恕不另行通知。继续使用即视为接受本声明。",
            )
            paragraphs.forEachIndexed { index, text ->
                if (index > 0) Spacer(Modifier.height(10.dp))
                Text(text, fontSize = 13.sp, color = p.sub)
            }
        }
    }
}
