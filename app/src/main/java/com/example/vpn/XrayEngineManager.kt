package com.example.vpn

import android.content.Context
import android.util.Log
import java.io.File
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.lang.reflect.UndeclaredThrowableException

enum class CoreBinaryType(val labelRu: String) {
    LIBV2RAY("libv2ray.aar"),
    LIBXRAY("libxray.aar"),
    NONE("Не установлено");
}

sealed interface CoreStartResult {
    data class Running(val engine: CoreBinaryType, val messageRu: String) : CoreStartResult
    data class TunOnly(val messageRu: String) : CoreStartResult
    data class Failed(val errorRu: String) : CoreStartResult
}

/**
 * Manages lifecycle of the embedded Xray-core native library (libv2ray.aar / libxray.aar).
 *
 * For 2dust/AndroidLibXrayLite v26.12.22+, CoreController.startLoop(configJson, tunFd)
 * exports xray.tun.fd to Xray-core so the native "protocol": "tun" inbound processes
 * raw IP packets directly from VpnService's ParcelFileDescriptor without an external
 * tun2socks binary.
 */
class XrayEngineManager(private val context: Context) {

    private var activeController: Any? = null
    private var activeEngineType: CoreBinaryType = CoreBinaryType.NONE

    fun detectBinary(): CoreBinaryType {
        return when {
            hasClass("libv2ray.Libv2ray") -> CoreBinaryType.LIBV2RAY
            hasClass("go.libxray.Libxray") || hasClass("libxray.Libxray") -> CoreBinaryType.LIBXRAY
            else -> CoreBinaryType.NONE
        }
    }

    fun getCoreVersionString(): String {
        return runCatching {
            val clazz = findClass("libv2ray.Libv2ray")
            if (clazz != null) {
                val method = clazz.methods.firstOrNull {
                    (it.name == "checkVersionX" || it.name == "checkVersion") && it.parameterCount == 0
                }
                val res = method?.invoke(null)?.toString()?.trim()
                if (!res.isNullOrBlank()) return "Xray $res"
            }
            val libxray = findClass("go.libxray.Libxray") ?: findClass("libxray.Libxray")
            if (libxray != null) {
                val method = libxray.methods.firstOrNull {
                    it.name.contains("version", ignoreCase = true) && it.parameterCount == 0
                }
                val res = method?.invoke(null)?.toString()?.trim()
                if (!res.isNullOrBlank()) return "Xray $res"
            }
            "Xray-core v26"
        }.getOrDefault("Xray-core v26")
    }

    fun hasGeoAssets(): Boolean {
        val dir = File(context.filesDir, ASSETS_DIR_NAME)
        val geoipOk = File(dir, "geoip.dat").let { it.exists() && it.length() > 0L } || assetExists("geoip.dat")
        val geositeOk = File(dir, "geosite.dat").let { it.exists() && it.length() > 0L } || assetExists("geosite.dat")
        return geoipOk && geositeOk
    }

    fun startCore(
        configJson: String,
        tunFd: Int,
        onProtectFd: (Int) -> Boolean = { false },
    ): CoreStartResult {
        stopCore()

        if (configJson.isBlank()) {
            LogManager.error(TAG, "Empty Xray JSON config")
            return CoreStartResult.Failed("Ошибка запуска libv2ray: пустой JSON-конфиг Xray")
        }

        val assetsDir = prepareGeoAssets()
        val geoipReady = File(assetsDir, "geoip.dat").let { it.exists() && it.length() > 0L }
        val geositeReady = File(assetsDir, "geosite.dat").let { it.exists() && it.length() > 0L }
        val hasTunInbound = configJson.contains("\"protocol\": \"tun\"") ||
            configJson.contains("\"protocol\":\"tun\"")
        val detected = detectBinary()

        LogManager.info(
            TAG,
            "startCore binary=$detected, tunFd=$tunFd, tunInbound=$hasTunInbound, " +
                "socks=127.0.0.1:${XrayConfigGenerator.DEFAULT_SOCKS_PORT}, " +
                "geoip=$geoipReady, geosite=$geositeReady, configLen=${configJson.length}"
        )

        return when (detected) {
            CoreBinaryType.LIBV2RAY -> startLibv2ray(configJson, tunFd, assetsDir, hasTunInbound, onProtectFd)
            CoreBinaryType.LIBXRAY -> startLibxray(configJson, tunFd, assetsDir)
            CoreBinaryType.NONE -> {
                activeEngineType = CoreBinaryType.NONE
                LogManager.warn(TAG, "No .aar binary found; running in TUN-only mode")
                CoreStartResult.TunOnly(
                    "Системный TUN поднят. Поместите libv2ray.aar или libxray.aar в app/libs/ для маршрутизации пакетов."
                )
            }
        }
    }

    private fun startLibv2ray(
        configJson: String,
        tunFd: Int,
        assetsDir: File,
        hasTunInbound: Boolean,
        onProtectFd: (Int) -> Boolean,
    ): CoreStartResult {
        var currentStep = "Class.forName(libv2ray.Libv2ray)"
        return try {
            val libClass = Class.forName("libv2ray.Libv2ray")
            LogManager.info(
                TAG,
                "Libv2ray API: ${describeMethods(libClass.methods, setOf("initCoreEnv", "newCoreController", "newV2RayPoint", "checkVersionX", "testConfig"))}"
            )

            // 1. Initialize geoip/geosite directory and core env before creating CoreController
            currentStep = "initCoreEnv"
            val initEnvMethod = libClass.methods.firstOrNull {
                it.name == "initCoreEnv" &&
                    it.parameterCount == 2 &&
                    it.parameterTypes[0] == String::class.java &&
                    it.parameterTypes[1] == String::class.java
            } ?: libClass.methods.firstOrNull {
                it.name == "initCoreEnv" &&
                    it.parameterCount == 1 &&
                    it.parameterTypes[0] == String::class.java
            }

            if (initEnvMethod != null) {
                if (initEnvMethod.parameterCount == 2) {
                    LogManager.info(TAG, "Calling initCoreEnv(${assetsDir.absolutePath}, \"\")")
                    initEnvMethod.invoke(null, assetsDir.absolutePath, "")
                } else {
                    LogManager.info(TAG, "Calling initCoreEnv(${assetsDir.absolutePath})")
                    initEnvMethod.invoke(null, assetsDir.absolutePath)
                }
            } else {
                LogManager.warn(TAG, "Libv2ray.initCoreEnv not found; continuing")
            }

            // 2. AndroidLibXrayLite API: Libv2ray.newCoreController(CoreCallbackHandler)
            val newControllerMethod = libClass.methods.firstOrNull {
                it.name == "newCoreController" && it.parameterCount == 1
            }

            if (newControllerMethod != null) {
                currentStep = "newCoreController"
                val handlerType = newControllerMethod.parameterTypes[0]
                LogManager.info(TAG, "CoreCallbackHandler=${handlerType.name} [${describeMethods(handlerType.methods)}]")
                val callbackProxy = createCallbackProxy(handlerType, onProtectFd)
                val controller = newControllerMethod.invoke(null, callbackProxy)
                    ?: return CoreStartResult.Failed("Ошибка libv2ray [newCoreController]: вернул null")

                // 3. Dynamically select startLoop overload — prefer (String, int/long) so tunFd is passed as xray.tun.fd
                currentStep = "startLoop"
                val startLoopCandidates = controller.javaClass.methods.filter { it.name == "startLoop" }
                LogManager.info(TAG, "startLoop overloads: ${describeMethods(startLoopCandidates.toTypedArray())}")

                val twoArgMethod = startLoopCandidates.firstOrNull { method ->
                    method.parameterCount == 2 &&
                        method.parameterTypes[0] == String::class.java &&
                        isNumericType(method.parameterTypes[1])
                }
                val oneArgMethod = startLoopCandidates.firstOrNull { method ->
                    method.parameterCount == 1 &&
                        method.parameterTypes[0] == String::class.java
                }

                when {
                    twoArgMethod != null -> {
                        val fdArg: Any = convertNumericArg(tunFd, twoArgMethod.parameterTypes[1])
                        LogManager.info(
                            TAG,
                            "Invoking ${formatSignature(twoArgMethod)} (tunFd=$fdArg, nativeTun=$hasTunInbound)"
                        )
                        twoArgMethod.invoke(controller, configJson, fdArg)
                    }
                    oneArgMethod != null -> {
                        LogManager.warn(
                            TAG,
                            "No 2-arg startLoop(String, int) found; invoking ${formatSignature(oneArgMethod)} without tunFd"
                        )
                        oneArgMethod.invoke(controller, configJson)
                    }
                    else -> {
                        val sigs = describeMethods(startLoopCandidates.toTypedArray())
                        return CoreStartResult.Failed("Метод startLoop с совместимой сигнатурой не найден ($sigs)")
                    }
                }

                activeController = controller
                activeEngineType = CoreBinaryType.LIBV2RAY
                val msg = if (hasTunInbound && twoArgMethod != null) {
                    "Туннель активен (libv2ray TUN • FD $tunFd • :${XrayConfigGenerator.DEFAULT_SOCKS_PORT})"
                } else {
                    "Туннель активен (libv2ray.aar • FD $tunFd)"
                }
                LogManager.info(TAG, msg)
                return CoreStartResult.Running(CoreBinaryType.LIBV2RAY, msg)
            }

            // Legacy fallback: Libv2ray.newV2RayPoint(V2RayVPNServiceSupportsSet, ...)
            val newPointMethod = libClass.methods.firstOrNull {
                it.name == "newV2RayPoint" && it.parameterCount >= 1
            }
            if (newPointMethod != null) {
                currentStep = "newV2RayPoint"
                val handlerType = newPointMethod.parameterTypes[0]
                LogManager.info(TAG, "Legacy V2RayVPNServiceSupportsSet=${handlerType.name} [${describeMethods(handlerType.methods)}]")
                val proxy = createCallbackProxy(handlerType, onProtectFd)
                val args = arrayOfNulls<Any?>(newPointMethod.parameterCount)
                args[0] = proxy
                if (args.size > 1 && newPointMethod.parameterTypes[1] == java.lang.Boolean.TYPE) {
                    args[1] = false
                }
                val point = newPointMethod.invoke(null, *args)
                    ?: return CoreStartResult.Failed("Ошибка libv2ray [newV2RayPoint]: вернул null")

                currentStep = "setConfigureFileContent"
                point.javaClass.methods.firstOrNull {
                    it.name == "setConfigureFileContent" && it.parameterCount == 1
                }?.invoke(point, configJson)

                currentStep = "runLoop"
                val runLoopMethod = point.javaClass.methods.firstOrNull {
                    it.name == "runLoop" && it.parameterCount == 1
                } ?: point.javaClass.methods.firstOrNull {
                    it.name == "runLoop" && it.parameterCount == 0
                }
                when (runLoopMethod?.parameterCount) {
                    1 -> runLoopMethod.invoke(point, false)
                    0 -> runLoopMethod.invoke(point)
                    else -> return CoreStartResult.Failed("Метод runLoop не найден в V2RayPoint")
                }

                activeController = point
                activeEngineType = CoreBinaryType.LIBV2RAY
                val msg = "Туннель активен (V2RayPoint • FD $tunFd)"
                LogManager.info(TAG, msg)
                return CoreStartResult.Running(CoreBinaryType.LIBV2RAY, msg)
            }

            CoreStartResult.Failed("Неизвестный API libv2ray.aar (нет newCoreController/newV2RayPoint)")
        } catch (ex: Throwable) {
            val real = ex.unwrap()
            val detail = formatThrowable(real)
            LogManager.error(TAG, "Ошибка libv2ray [$currentStep]", ex)
            if (real !== ex) {
                Log.e(TAG, "Original wrapper [$currentStep]: ${ex.javaClass.name}", ex)
            }
            CoreStartResult.Failed("Ошибка libv2ray [$currentStep]: $detail")
        }
    }

    private fun startLibxray(configJson: String, tunFd: Int, assetsDir: File): CoreStartResult {
        var currentStep = "Class.forName(Libxray)"
        return try {
            val clazz = findClass("go.libxray.Libxray") ?: findClass("libxray.Libxray")
                ?: return CoreStartResult.Failed("Класс Libxray не найден")

            val runJson = clazz.methods.firstOrNull {
                it.name.equals("runXrayFromJSON", ignoreCase = true) && it.parameterCount == 2
            }
            if (runJson != null) {
                currentStep = "runXrayFromJSON"
                runJson.invoke(null, assetsDir.absolutePath, configJson)
                activeController = clazz
                activeEngineType = CoreBinaryType.LIBXRAY
                val msg = "Туннель активен (libxray.aar • FD $tunFd)"
                LogManager.info(TAG, msg)
                return CoreStartResult.Running(CoreBinaryType.LIBXRAY, msg)
            }

            val runSimple = clazz.methods.firstOrNull {
                it.name.equals("runXray", ignoreCase = true) && it.parameterCount == 1
            }
            if (runSimple != null) {
                currentStep = "runXray"
                runSimple.invoke(null, configJson)
                activeController = clazz
                activeEngineType = CoreBinaryType.LIBXRAY
                val msg = "Туннель активен (libxray.aar • FD $tunFd)"
                LogManager.info(TAG, msg)
                return CoreStartResult.Running(CoreBinaryType.LIBXRAY, msg)
            }

            CoreStartResult.Failed("Метод runXrayFromJSON не найден в libxray.aar")
        } catch (ex: Throwable) {
            val real = ex.unwrap()
            val detail = formatThrowable(real)
            LogManager.error(TAG, "Ошибка libxray [$currentStep]", ex)
            CoreStartResult.Failed("Ошибка libxray [$currentStep]: $detail")
        }
    }

    private fun createCallbackProxy(
        handlerType: Class<*>,
        onProtectFd: (Int) -> Boolean,
    ): Any {
        return Proxy.newProxyInstance(
            handlerType.classLoader ?: javaClass.classLoader,
            arrayOf(handlerType),
        ) { proxy, method, args ->
            when (method.name) {
                "hashCode" -> System.identityHashCode(proxy)
                "equals" -> proxy === args?.firstOrNull()
                "toString" -> "PulseCoreCallbackHandler"
                "startup" -> {
                    LogManager.info(TAG, "callback: startup()")
                    defaultReturnValue(method.returnType)
                }
                "shutdown" -> {
                    LogManager.info(TAG, "callback: shutdown()")
                    defaultReturnValue(method.returnType)
                }
                "onEmitStatus" -> {
                    val code = args?.getOrNull(0)
                    val msg = args?.getOrNull(1)?.toString().orEmpty()
                    LogManager.info(TAG, "libv2ray status($code): $msg")
                    defaultReturnValue(method.returnType)
                }
                "protect" -> {
                    val fd = (args?.getOrNull(0) as? Number)?.toInt() ?: -1
                    val ok = if (fd > 0) onProtectFd(fd) else false
                    LogManager.info(TAG, "protect(fd=$fd) -> $ok")
                    when (method.returnType) {
                        java.lang.Boolean.TYPE, java.lang.Boolean::class.java -> ok
                        java.lang.Long.TYPE, java.lang.Long::class.java -> if (ok) 0L else 1L
                        java.lang.Integer.TYPE, java.lang.Integer::class.java -> if (ok) 0 else 1
                        else -> null
                    }
                }
                else -> {
                    LogManager.info(TAG, "callback: ${method.name}(${args?.joinToString() ?: ""})")
                    defaultReturnValue(method.returnType)
                }
            }
        }
    }

    private fun defaultReturnValue(returnType: Class<*>): Any? = when (returnType) {
        java.lang.Long.TYPE, java.lang.Long::class.java -> 0L
        java.lang.Integer.TYPE, java.lang.Integer::class.java -> 0
        java.lang.Short.TYPE, java.lang.Short::class.java -> 0.toShort()
        java.lang.Byte.TYPE, java.lang.Byte::class.java -> 0.toByte()
        java.lang.Boolean.TYPE, java.lang.Boolean::class.java -> false
        String::class.java -> ""
        Void.TYPE -> null
        else -> null
    }

    fun queryStats(tag: String = "proxy"): Pair<Long, Long>? {
        val controller = activeController ?: return null
        if (activeEngineType != CoreBinaryType.LIBV2RAY) return null
        return runCatching {
            val method = controller.javaClass.methods.firstOrNull {
                it.name == "queryStats" && it.parameterCount == 2
            } ?: return null
            val dl = (method.invoke(controller, tag, "downlink") as? Number)?.toLong() ?: 0L
            val ul = (method.invoke(controller, tag, "uplink") as? Number)?.toLong() ?: 0L
            dl.coerceAtLeast(0L) to ul.coerceAtLeast(0L)
        }.getOrNull()
    }

    fun stopCore() {
        val controller = activeController ?: return
        LogManager.info(TAG, "Stopping core ($activeEngineType)...")
        runCatching {
            when (activeEngineType) {
                CoreBinaryType.LIBV2RAY -> {
                    controller.javaClass.methods.firstOrNull {
                        it.name == "stopLoop" && it.parameterCount == 0
                    }?.invoke(controller)
                }
                CoreBinaryType.LIBXRAY -> {
                    val clazz = controller as? Class<*> ?: controller.javaClass
                    clazz.methods.firstOrNull {
                        it.name.equals("stopXray", ignoreCase = true) && it.parameterCount == 0
                    }?.invoke(null)
                }
                CoreBinaryType.NONE -> Unit
            }
            LogManager.info(TAG, "Core stopped cleanly")
        }.onFailure { err ->
            LogManager.error(TAG, "Error stopping core", err)
        }
        activeController = null
        activeEngineType = CoreBinaryType.NONE
    }

    fun prepareGeoAssets(): File {
        val targetDir = File(context.filesDir, ASSETS_DIR_NAME).apply { mkdirs() }
        val assetFiles = listOf("geoip.dat", "geosite.dat")
        assetFiles.forEach { fileName ->
            val outFile = File(targetDir, fileName)
            if (!outFile.exists() || outFile.length() == 0L) {
                val tmpFile = File(targetDir, "$fileName.tmp")
                runCatching {
                    context.assets.open(fileName).use { input ->
                        tmpFile.outputStream().use { output -> input.copyTo(output) }
                    }
                    if (tmpFile.length() > 0L) {
                        if (outFile.exists()) outFile.delete()
                        if (!tmpFile.renameTo(outFile)) {
                            tmpFile.copyTo(outFile, overwrite = true)
                            tmpFile.delete()
                        }
                        LogManager.info(TAG, "Copied $fileName (${outFile.length()} B)")
                    } else {
                        tmpFile.delete()
                        LogManager.warn(TAG, "Asset $fileName is 0 bytes")
                    }
                }.onFailure { err ->
                    tmpFile.delete()
                    LogManager.warn(TAG, "Asset $fileName unavailable: ${formatThrowable(err)}")
                }
            } else {
                LogManager.info(TAG, "Geo asset OK: $fileName (${outFile.length()} B)")
            }
        }
        return targetDir
    }

    private fun assetExists(fileName: String): Boolean = runCatching {
        context.assets.open(fileName).use { true }
    }.getOrDefault(false)

    private fun isNumericType(type: Class<*>): Boolean =
        type == java.lang.Integer.TYPE ||
            type == java.lang.Integer::class.java ||
            type == java.lang.Long.TYPE ||
            type == java.lang.Long::class.java

    private fun convertNumericArg(value: Int, targetType: Class<*>): Any =
        if (targetType == java.lang.Long.TYPE || targetType == java.lang.Long::class.java) {
            value.toLong()
        } else {
            value
        }

    private fun describeMethods(methods: Array<Method>, filterNames: Set<String>? = null): String {
        val list = if (filterNames != null) {
            methods.filter { it.name in filterNames }
        } else {
            methods.toList()
        }
        return list.joinToString(", ") { formatSignature(it) }.ifBlank { "none" }
    }

    private fun formatSignature(method: Method): String {
        val params = method.parameterTypes.joinToString(",") { it.simpleName }
        return "${method.name}($params):${method.returnType.simpleName}"
    }

    private fun hasClass(name: String): Boolean = findClass(name) != null

    private fun findClass(name: String): Class<*>? = runCatching { Class.forName(name) }.getOrNull()

    companion object {
        private const val TAG = "XrayEngineManager"
        private const val ASSETS_DIR_NAME = "xray_assets"

        fun unwrapThrowable(error: Throwable): Throwable = error.unwrap()

        fun formatThrowable(error: Throwable): String {
            val real = error.unwrap()
            val cls = real.javaClass.simpleName.ifBlank { real.javaClass.name }
            val msg = real.message?.trim()?.takeIf { it.isNotEmpty() }
                ?: real.stackTraceToString().take(200)
            return "$cls: $msg"
        }
    }
}

fun Throwable.unwrap(): Throwable {
    var t: Throwable = this
    var depth = 0
    while (depth < 8) {
        val next = when (t) {
            is InvocationTargetException -> t.targetException ?: t.cause
            is UndeclaredThrowableException -> t.undeclaredThrowable ?: t.cause
            else -> null
        }
        if (next == null || next === t) break
        t = next
        depth++
    }
    return t
}
