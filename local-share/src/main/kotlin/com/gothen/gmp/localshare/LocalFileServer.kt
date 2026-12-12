package com.gothen.gmp.localshare

import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * 插件自带的极简本地文件服务：`http://127.0.0.1:随机端口/f/<编号>`。
 *
 * 为什么不用 `file:` 地址：GMP 的音源接口只收 http(s) 链接，
 * 把本地文件直接丢给本体是放不出来的。这里自己起一个只监听回环地址的小服务，
 * 插件就能在**任何版本**的本体上工作，不需要本体为插件改一行代码。
 *
 * 只做 GET、只服务明确登记过的文件、只绑 127.0.0.1，外部访问不到。
 */
object LocalFileServer {

    private val ids = AtomicInteger()
    private val files = ConcurrentHashMap<Int, File>()

    @Volatile private var port = -1

    /** 登记一个文件，返回它的 URL；服务没起来就先起来 */
    fun url(file: File): String? {
        if (!file.isFile) return null
        val id = ids.incrementAndGet()
        files[id] = file
        val p = ensureStarted() ?: return null
        return "http://127.0.0.1:$p/f/$id"
    }

    private fun ensureStarted(): Int? {
        port.takeIf { it > 0 }?.let { return it }
        synchronized(this) {
            port.takeIf { it > 0 }?.let { return it }
            return try {
                val socket = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
                port = socket.localPort
                Thread({ acceptLoop(socket) }, "Gothen-LocalShare-HTTP").apply {
                    isDaemon = true
                    priority = Thread.MIN_PRIORITY
                    start()
                }
                port
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun acceptLoop(socket: ServerSocket) {
        while (!socket.isClosed) {
            val client = try {
                socket.accept()
            } catch (_: Exception) {
                return
            }
            try {
                client.soTimeout = 10_000
                val input = client.getInputStream().bufferedReader()
                val requestLine = input.readLine() ?: continue
                // 把请求头读干净，不然客户端可能看到 RST
                while (true) {
                    val line = input.readLine() ?: break
                    if (line.isEmpty()) break
                }
                val path = requestLine.split(' ').getOrNull(1).orEmpty()
                val id = path.trim('/').removePrefix("f/").toIntOrNull()
                val file = id?.let { files[it] }
                val output = client.getOutputStream()
                if (file == null || !file.isFile) {
                    val body = "not found".toByteArray()
                    output.write(("HTTP/1.1 404 Not Found\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n").toByteArray())
                    output.write(body)
                } else {
                    val length = file.length()
                    output.write(("HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\nContent-Length: $length\r\nConnection: close\r\n\r\n").toByteArray())
                    file.inputStream().use { it.copyTo(output, 64 * 1024) }
                }
                output.flush()
            } catch (_: Exception) {
            } finally {
                try {
                    client.close()
                } catch (_: Exception) {
                }
            }
        }
    }
}
