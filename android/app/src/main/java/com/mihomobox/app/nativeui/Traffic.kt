package com.mihomobox.app.nativeui

import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import org.json.JSONObject

/**
 * 联通官方身份验证页（https://img.client.10010.com/loginRisk/index.html）。
 * 官方流程：把登录接口返回的完整上下文 postMessage 给验证页，用户在
 * 页内完成图形/滑块等验证后，页面 postMessage 回 code=0000 +
 * resultToken（0001 为取消，myLoad 为页面就绪需重发上下文）。
 * 只加载官方域名+路径，消息只认官方来源。
 */
@Composable
internal fun UnicomVerifyDialog(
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
            Spacer(Modifier.height(8.dp))
            if (!valid) {
                Text("联通返回的验证地址不合法，请先在「中国联通」App 完成验证再试。", fontSize = 13.sp, color = Color(0xFF8A6D3B))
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
