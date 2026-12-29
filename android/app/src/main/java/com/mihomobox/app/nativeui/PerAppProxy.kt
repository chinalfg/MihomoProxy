package com.mihomobox.app.nativeui

import android.content.Context
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mihomobox.app.PerAppProxyStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

// ================================================================ 分应用代理
// 模式/名单存 PerAppProxyStore（SharedPreferences），MihomoVpnService 建立
// TUN 时用 Builder.addAllowedApplication / addDisallowedApplication 应用。
// 改动即时保存，重启 VPN 后生效（运行中可点「立即重启」）。

private data class AppEntry(
    val label: String,
    val pkg: String,
    val system: Boolean,
    val icon: Bitmap?,
)

private fun loadApps(context: Context): List<AppEntry> {
    val pm = context.packageManager
    val self = context.packageName
    return pm.getInstalledApplications(0)
        .filter { it.packageName != self }
        .map { info ->
            val label = try {
                pm.getApplicationLabel(info).toString()
            } catch (e: Exception) {
                info.packageName
            }
            val icon = try {
                val d = pm.getApplicationIcon(info)
                if (d is BitmapDrawable && d.bitmap != null) {
                    d.bitmap
                } else {
                    val size = 96
                    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bmp)
                    d.setBounds(0, 0, size, size)
                    d.draw(canvas)
                    bmp
                }
            } catch (e: Exception) {
                null
            }
            AppEntry(
                label = label,
                pkg = info.packageName,
                system = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                icon = icon,
            )
        }
        .sortedWith(compareBy({ it.system }, { it.label.lowercase() }))
}

/** 跟设置里一样的实白卡：不带毛玻璃透明度，浅色即纯白。 */
@Composable
private fun SolidWhiteCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = LiveTheme.palette.card),
        border = BorderStroke(1.dp, BorderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(Modifier.padding(18.dp)) { content() }
    }
}

@Composable
fun PerAppProxyPage(state: AppState, onBack: () -> Unit, embedded: Boolean = false) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(PerAppProxyStore.getMode(context)) }
    var selected by remember {
        mutableStateOf(PerAppProxyStore.getPackages(context).toSet())
    }
    var apps by remember { mutableStateOf<List<AppEntry>?>(null) }
    var query by remember { mutableStateOf("") }
    var showSystem by remember { mutableStateOf(false) }
    var restarting by remember { mutableStateOf(false) }
    // 本次进入页面后是否改过（运行中才需要提示重启）
    var dirty by remember { mutableStateOf(false) }
    // 内嵌展开时先铺前 60 个（已选排最前），点「显示全部」再铺完，
    // 避免整表一次组合卡顿；搜索/切系统应用后回到前 60 个。
    var showAllApps by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) { loadApps(context) }
    }
    LaunchedEffect(query, showSystem) { showAllApps = false }

    fun saveMode(m: String) {
        mode = m
        PerAppProxyStore.setMode(context, m)
        dirty = true
    }

    fun toggle(pkg: String, on: Boolean) {
        selected = if (on) selected + pkg else selected - pkg
        PerAppProxyStore.setPackages(context, selected)
        dirty = true
    }

    val filtered = remember(apps, query, showSystem, selected) {
        val q = query.trim().lowercase()
        (apps ?: emptyList()).filter { app ->
            (showSystem || !app.system || app.pkg in selected) &&
                (q.isEmpty() || app.label.lowercase().contains(q) ||
                    app.pkg.lowercase().contains(q))
        }.sortedWith(
            compareByDescending<AppEntry> { it.pkg in selected }
                .thenBy { it.system }
                .thenBy { it.label.lowercase() }
        )
    }

    // 模式三选一 + 说明 + 重启提示（内嵌/独立页共用，内嵌不套卡）
    @Composable
    fun modeBlock() {
        Column {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(50))
                    .background(BorderColor.copy(alpha = 0.55f))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                listOf(
                    PerAppProxyStore.MODE_ALL to "全部代理",
                    PerAppProxyStore.MODE_ALLOW to "仅选中走",
                    PerAppProxyStore.MODE_DENY to "选中不走",
                ).forEach { (value, label) ->
                    val on = value == mode
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(50))
                            .background(if (on) Teal else Color.Transparent)
                            .clickable(enabled = !on) { saveMode(value) }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            label,
                            fontSize = 14.sp,
                            color = if (on) Color.White else TextSub,
                            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                when (mode) {
                    PerAppProxyStore.MODE_ALLOW ->
                        "只有勾选的应用走代理，其余直连。没勾选时等同全部代理。"
                    PerAppProxyStore.MODE_DENY ->
                        "勾选的应用直连不走代理，其余全部走代理。"
                    else -> "所有应用都走代理，下面的勾选不生效。"
                },
                fontSize = 13.sp,
                color = TextSub,
            )
            if (state.running && dirty) {
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "改动重启后生效",
                        fontSize = 13.sp,
                        color = TextMain,
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        enabled = !restarting,
                        onClick = {
                            restarting = true
                            scope.launch {
                                try {
                                    Api.request("POST", "/api/core/restart", JSONObject())
                                    dirty = false
                                    Toast.makeText(
                                        context, "正在重启…", Toast.LENGTH_SHORT,
                                    ).show()
                                } catch (e: Exception) {
                                    Toast.makeText(
                                        context,
                                        e.message ?: "重启失败",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                } finally {
                                    restarting = false
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Teal),
                    ) {
                        Text(if (restarting) "重启中…" else "立即重启")
                    }
                }
            }
        }
    }

    @Composable
    fun searchBlock() {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("搜索应用", color = TextSub) },
                singleLine = true,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Teal,
                    unfocusedBorderColor = BorderColor,
                    focusedContainerColor = LiveTheme.palette.card,
                    unfocusedContainerColor = LiveTheme.palette.card,
                    focusedTextColor = TextMain,
                    unfocusedTextColor = TextMain,
                    cursorColor = Teal,
                ),
            )
            Spacer(Modifier.width(10.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Switch(
                    checked = showSystem,
                    onCheckedChange = { showSystem = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = Teal,
                        uncheckedThumbColor = Color.White,
                        uncheckedTrackColor = BorderColor,
                        uncheckedBorderColor = BorderColor,
                    ),
                )
                Text("系统应用", fontSize = 11.sp, color = TextSub)
            }
        }
    }

    @Composable
    fun countBlock() {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "已选 ${selected.size} 个",
                fontSize = 13.sp,
                color = TextSub,
                modifier = Modifier.weight(1f),
            )
            if (selected.isNotEmpty()) {
                TextButton(onClick = {
                    selected = emptySet()
                    PerAppProxyStore.setPackages(context, selected)
                    dirty = true
                }) {
                    Text("清空", color = TealDark, fontSize = 13.sp)
                }
            }
        }
    }

    // boxed=true：独立页每行一张小卡；内嵌展开时不画框，只留行+分隔线
    @Composable
    fun appRow(app: AppEntry, boxed: Boolean) {
        val on = app.pkg in selected
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .then(
                    if (boxed) {
                        Modifier
                            .background(LiveTheme.palette.card)
                            .border(1.dp, BorderColor, RoundedCornerShape(16.dp))
                    } else {
                        Modifier
                    }
                )
                .clickable { toggle(app.pkg, !on) }
                .padding(horizontal = if (boxed) 12.dp else 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (app.icon != null) {
                Image(
                    bitmap = app.icon.asImageBitmap(),
                    contentDescription = app.label,
                    modifier = Modifier.size(36.dp),
                )
            } else {
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(SoftColor),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        app.label.take(1),
                        color = TealDark,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    app.label,
                    color = TextMain,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    app.pkg + if (app.system) " · 系统" else "",
                    fontSize = 12.sp,
                    color = TextSub,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Checkbox(
                checked = on,
                onCheckedChange = { toggle(app.pkg, it) },
                colors = CheckboxDefaults.colors(
                    checkedColor = Teal,
                    uncheckedColor = TextSub,
                    checkmarkColor = Color.White,
                ),
            )
        }
    }

    if (embedded) {
        // 直接展开在设置组卡里：自然高度、无框、无内层滚动，
        // 跟着设置页整页一起滚动；长列表先铺 60 个防一次组合卡顿。
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            modeBlock()
            searchBlock()
            countBlock()
            when {
                apps == null -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(color = Teal, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("正在读取应用列表…", color = TextSub)
                }
                filtered.isEmpty() -> Text("没有匹配的应用", color = TextSub)
                else -> {
                    val visible = if (showAllApps) filtered else filtered.take(60)
                    Column {
                        visible.forEachIndexed { index, app ->
                            if (index > 0) {
                                HorizontalDivider(
                                    color = BorderColor,
                                    modifier = Modifier.padding(start = 52.dp),
                                )
                            }
                            appRow(app, boxed = false)
                        }
                    }
                    if (filtered.size > 60) {
                        TextButton(onClick = { showAllApps = !showAllApps }) {
                            Text(
                                if (showAllApps) "收起" else "显示全部 ${filtered.size} 个应用",
                                color = TealDark,
                                fontSize = 13.sp,
                            )
                        }
                    }
                }
            }
        }
        return
    }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(38.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(CardColor)
                        .clickable { onBack() },
                    contentAlignment = Alignment.Center,
                ) { Text("‹", fontSize = 20.sp, color = TextMain, maxLines = 1) }
                Spacer(Modifier.width(12.dp))
                Text(
                    "分应用代理",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextMain,
                )
            }
        }
        item { SolidWhiteCard { modeBlock() } }
        item { searchBlock() }
        item { countBlock() }
        if (apps == null) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(color = Teal, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("正在读取应用列表…", color = TextSub)
                }
            }
        } else if (filtered.isEmpty()) {
            item { Text("没有匹配的应用", color = TextSub) }
        } else {
            items(filtered, key = { it.pkg }) { app -> appRow(app, boxed = true) }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}
