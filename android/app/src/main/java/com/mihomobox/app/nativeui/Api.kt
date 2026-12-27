package com.mihomobox.app.nativeui

import android.content.Context
import android.widget.Toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext
import mobilebox.Mobilebox
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder

/**
 * 本机 Go 后端的数据层。端口由 Mobilebox.port() 给出（18080-18090 之间），
 * 与旧 WebView 壳拼 URL 的方式一致。所有请求异步执行、10 秒超时，
 * 错误统一转成中文提示。
 */
object Api {

    class ApiException(message: String) : Exception(message)

    private fun base(): String {
        val port = try {
            Mobilebox.port()
        } catch (t: Throwable) {
            18080L
        }
        return "http://127.0.0.1:$port"
    }

    fun enc(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun apiToken(): String = try {
        Mobilebox.token()
    } catch (t: Throwable) {
        ""
    }

    /** 发起请求并把响应解析为 JSONObject；空响应返回空对象。 */
    suspend fun request(
        method: String,
        path: String,
        body: JSONObject? = null,
        timeoutMs: Int = 10_000,
    ): JSONObject = withContext(Dispatchers.IO) {
        val text = rawRequest(method, path, body?.toString()?.toByteArray(Charsets.UTF_8),
            "application/json", timeoutMs)
        if (text.isBlank()) JSONObject() else JSONObject(text)
    }

    /** 上传二进制（导入内核文件用）。 */
    suspend fun upload(path: String, bytes: ByteArray, timeoutMs: Int = 60_000): JSONObject =
        withContext(Dispatchers.IO) {
            val text = rawRequest("POST", path, bytes, "application/octet-stream", timeoutMs)
            if (text.isBlank()) JSONObject() else JSONObject(text)
        }

    /**
     * 流式上传（导入内核用）：边读边发，不把几十 MB 内核整个读进内存。
     * 旧版 readBytes 全量进 RAM 再上传，大内核容易 OOM/卡死，看着像导入没反应。
     * size<=0 时用 chunked 传输，后端按上限截断。
     */
    suspend fun uploadStream(
        path: String,
        open: () -> InputStream?,
        size: Long,
        timeoutMs: Int = 120_000,
    ): JSONObject = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(base() + path).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = timeoutMs
                useCaches = false
                doOutput = true
                setRequestProperty("Content-Type", "application/octet-stream")
                setRequestProperty("X-API-Token", apiToken())
                if (size > 0) setFixedLengthStreamingMode(size)
                else setChunkedStreamingMode(64 * 1024)
            }
            val input = open() ?: throw ApiException("读取文件失败")
            input.use { ins ->
                conn.outputStream.use { out -> ins.copyTo(out, 64 * 1024) }
            }
            val code = conn.responseCode
            val stream: InputStream? = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.let { readAll(it) } ?: ""
            if (code !in 200..299) {
                val detail = try {
                    JSONObject(text).optString("detail")
                } catch (e: Exception) {
                    ""
                }
                throw ApiException(detail.ifBlank { "请求失败（$code）" })
            }
            if (text.isBlank()) JSONObject() else JSONObject(text)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw ApiException("请求超时，请稍后重试")
        } catch (e: ApiException) {
            throw e
        } catch (e: Exception) {
            throw ApiException("导入失败：${e.message ?: "未知错误"}")
        } finally {
            conn?.disconnect()
        }
    }

    private fun rawRequest(
        method: String,
        path: String,
        body: ByteArray?,
        contentType: String,
        timeoutMs: Int,
    ): String {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(base() + path).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                useCaches = false
                setRequestProperty("X-API-Token", apiToken())
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", contentType)
                    setFixedLengthStreamingMode(body.size)
                }
            }
            if (body != null) {
                conn.outputStream.use { it.write(body) }
            }
            val code = conn.responseCode
            val stream: InputStream? = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.let { readAll(it) } ?: ""
            if (code !in 200..299) {
                val detail = try {
                    JSONObject(text).optString("detail")
                } catch (e: Exception) {
                    ""
                }
                throw ApiException(detail.ifBlank { "请求失败（$code）" })
            }
            return text
        } catch (e: CancellationException) {
            // 协程取消（组合离开等）必须原样抛出，不能包成 ApiException，
            // 否则「rememberCoroutineScope left the composition」会被 toast 出来
            throw e
        } catch (e: SocketTimeoutException) {
            throw ApiException("请求超时，请稍后重试")
        } catch (e: ApiException) {
            throw e
        } catch (e: Exception) {
            throw ApiException("无法连接本机后端：${e.message ?: "未知错误"}")
        } finally {
            conn?.disconnect()
        }
    }

    private fun readAll(stream: InputStream): String {
        val sb = StringBuilder()
        BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
            val buf = CharArray(8192)
            while (true) {
                val n = reader.read(buf)
                if (n < 0) break
                sb.append(buf, 0, n)
            }
        }
        return sb.toString()
    }
}

/**
 * 不随组合取消的应用级 scope：电源启停轮询、模式/TUN 切换、覆写提交这类
 * 长任务用它，页面切走/弹窗关闭也不会被 rememberCoroutineScope 取消打断。
 */
object AppScope : CoroutineScope by CoroutineScope(SupervisorJob() + Dispatchers.Main)

/** 把异常转成给用户看的中文文案；协程取消返回空串，调用方静默不提示。 */
fun friendlyError(e: Throwable): String =
    if (e is CancellationException) ""
    else (e as? Api.ApiException)?.message ?: (e.message ?: "操作失败，请稍后重试")

/** 弹错误 toast；协程取消/空文案静默。 */
fun showErrorToast(context: Context, e: Throwable, long: Boolean = true) {
    val msg = friendlyError(e)
    if (msg.isBlank()) return
    Toast.makeText(context, msg, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
}
