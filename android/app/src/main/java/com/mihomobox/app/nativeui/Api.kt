package com.mihomobox.app.nativeui

import android.content.Context
import android.widget.Toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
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
 * 与旧版界面拼 URL 的方式一致。所有请求异步执行、10 秒超时，
 * 错误统一转成中文提示。
 */
object Api {

    /**
     * [errors] 是后端 400 校验失败时逐条给出的原因（如 structure 保存的
     * errors[]），表单页逐条展示；普通错误为空列表，只看 message。
     */
    class ApiException(message: String, val errors: List<String> = emptyList()) :
        Exception(message)

    private fun base(): String {
        val port = try {
            Mobilebox.port()
        } catch (t: Throwable) {
            18080L
        }
        return "http://127.0.0.1:$port"
    }

    fun enc(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    /**
     * 写操作代次：任一非 GET 请求成功后递增。页面进程缓存
     * （订阅列表/代理筛选等）记下加载时的代次，代次变了说明
     * 期间有保存/更新/切换，缓存自动失效重拉；没变且在 TTL 内
     * 进页直接用缓存，不再同数据多入口各拉一遍。
     */
    private val mutationGen = AtomicLong(0)
    fun generation(): Long = mutationGen.get()

    // GET 在途合并（single-flight）：同 method+path+超时+body 的
    // 并发 GET 只发一趟，后来者等同一结果（预热与进页 load、
    // overview 多处轮询、structure 重复打开都靠它去重）。
    // 只合并在途、不做 TTL 缓存：轮询语义不变，拿到的一定是
    // 本轮新数据；某个调用方取消不影响共享请求。
    private val inflightGets = ConcurrentHashMap<String, CompletableDeferred<String>>()
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private suspend fun execute(
        method: String,
        path: String,
        bodyText: String?,
        timeoutMs: Int,
    ): String {
        if (method != "GET") {
            try {
                return withContext(Dispatchers.IO) {
                    rawRequest(method, path, bodyText?.toByteArray(Charsets.UTF_8),
                        "application/json", timeoutMs)
                }
            } finally {
                // 失败/取消也递增：请求可能已被后端执行（如切页取消时
                // socket 已发出），缓存必须失效；误失效只是多拉一次。
                mutationGen.incrementAndGet()
            }
        }
        val key = method + "|" + path + "|" + timeoutMs + "|" + (bodyText ?: "")
        val mine = CompletableDeferred<String>()
        val existing = inflightGets.putIfAbsent(key, mine)
        if (existing != null) return existing.await()
        ioScope.launch {
            try {
                mine.complete(
                    rawRequest(method, path, bodyText?.toByteArray(Charsets.UTF_8),
                        "application/json", timeoutMs)
                )
            } catch (e: Throwable) {
                mine.completeExceptionally(e)
            } finally {
                inflightGets.remove(key, mine)
            }
        }
        return mine.await()
    }

    /** 发起请求并把响应解析为 JSONObject；空响应返回空对象。 */
    suspend fun request(
        method: String,
        path: String,
        body: JSONObject? = null,
        timeoutMs: Int = 10_000,
    ): JSONObject {
        val text = execute(method, path, body?.toString(), timeoutMs)
        return if (text.isBlank()) JSONObject() else JSONObject(text)
    }

    /**
     * 原始文本版请求：body 与响应都不经 org.json。配置表单（structure）
     * 的键序有意义，org.json 解析/序列化会洗掉顺序，所以表单走
     * OrderedJson 的保序解析 + 这里的原始文本通道。
     */
    suspend fun requestText(
        method: String,
        path: String,
        bodyText: String? = null,
        timeoutMs: Int = 10_000,
    ): String = execute(method, path, bodyText, timeoutMs)

    /** 上传二进制（导入内核文件用）。 */
    suspend fun upload(path: String, bytes: ByteArray, timeoutMs: Int = 60_000): JSONObject =
        try {
            withContext(Dispatchers.IO) {
                val text = rawRequest("POST", path, bytes, "application/octet-stream", timeoutMs)
                if (text.isBlank()) JSONObject() else JSONObject(text)
            }
        } finally {
            mutationGen.incrementAndGet()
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
                var detail = ""
                var errs = emptyList<String>()
                try {
                    val obj = JSONObject(text)
                    detail = obj.optString("detail")
                    val arr = obj.optJSONArray("errors")
                    if (arr != null) {
                        errs = (0 until arr.length()).map { arr.optString(it) }
                            .filter { it.isNotBlank() }
                    }
                } catch (e: Exception) {
                    // 非 JSON 错误体，只报状态码
                }
                throw ApiException(detail.ifBlank { "请求失败（$code）" }, errs)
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
            mutationGen.incrementAndGet()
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
                var detail = ""
                var errs = emptyList<String>()
                try {
                    val obj = JSONObject(text)
                    detail = obj.optString("detail")
                    val arr = obj.optJSONArray("errors")
                    if (arr != null) {
                        errs = (0 until arr.length()).map { arr.optString(it) }
                            .filter { it.isNotBlank() }
                    }
                } catch (e: Exception) {
                    // 非 JSON 错误体，只报状态码
                }
                throw ApiException(detail.ifBlank { "请求失败（$code）" }, errs)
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
