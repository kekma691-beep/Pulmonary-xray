package com.example.vpn

import android.content.Context
import android.util.Log
import java.io.File
import java.lang.reflect.Proxy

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
 * Uses reflection adapters so the app compiles cleanly without binary .aar files present,
 * and activates the full Xray packet engine automatically as soon as libv2ray.aar or
 * libxray.aar is placed into app/libs/ (and geoip.dat/geosite.dat into app/src/main/assets/).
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
                val method = clazz.methods.firstOrNull { it.name == "checkVersionX" && it.parameterCount == 0 }
                val res = method?.invoke(null)?.toString()?.trim()
                if (!res.isNullOrBlank()) return "Xray $res"
            }
            val libxray = findClass("go.libxray.Libxray") ?: findClass("libxray.Libxray")
            if (libxray != null) {
                val method = libxray.methods.firstOrNull { it.name.contains("version", ignoreCase = true) && it.parameterCount == 0 }
                val res = method?.invoke(null)?.toString()?.trim()
                if (!res.isNullOrBlank()) return "Xray $res"
            }
            "Xray-core v25.3.6"
        }.getOrDefault("Xray-core v25.3.6")
    }

    fun startCore(configJson: String, tunFd: Int): CoreStartResult {
        stopCore()

        val assetsDir = prepareGeoAssets()
        val detected = detectBinary()
        Log.i(TAG, "Detected Xray binary: $detected, tunFd=$tunFd, assetsDir=${assetsDir.absolutePath}")

        return when (detected) {
            CoreBinaryType.LIBV2RAY -> startLibv2ray(configJson, tunFd, assetsDir)
            CoreBinaryType.LIBXRAY -> startLibxray(configJson, tunFd, assetsDir)
            CoreBinaryType.NONE -> {
                activeEngineType = CoreBinaryType.NONE
                CoreStartResult.TunOnly(
                    "Системный TUN поднят. Поместите libv2ray.aar или libxray.aar в app/libs/ для маршрутизации пакетов."
                )
            }
        }
    }

    private fun startLibv2ray(configJson: String, tunFd: Int, assetsDir: File): CoreStartResult {
        return runCatching {
            val libClass = Class.forName("libv2ray.Libv2ray")

            // Initialize geoip/geosite directory if supported
            libClass.methods.firstOrNull { it.name == "initCoreEnv" && it.parameterCount == 2 }
                ?.invoke(null, assetsDir.absolutePath, "")

            // Newer AndroidLibXrayLite API: Libv2ray.newCoreController(CoreCallbackHandler)
            val newControllerMethod = libClass.methods.firstOrNull {
                it.name == "newCoreController" && it.parameterCount == 1
            }

            if (newControllerMethod != null) {
                val handlerType = newControllerMethod.parameterTypes[0]
                val callbackProxy = Proxy.newProxyInstance(
                    handlerType.classLoader,
                    arrayOf(handlerType),
                ) { _, method, _ ->
                    when (method.returnType) {
                        java.lang.Long.TYPE -> 0L
                        java.lang.Integer.TYPE -> 0
                        java.lang.Boolean.TYPE -> false
                        else -> null
                    }
                }
                val controller = newControllerMethod.invoke(null, callbackProxy)
                    ?: return CoreStartResult.Failed("newCoreController вернул null")

                val startLoop = controller.javaClass.methods.firstOrNull {
                    it.name == "startLoop" && it.parameterCount == 1
                } ?: controller.javaClass.methods.firstOrNull {
                    it.name == "startLoop" && it.parameterCount == 2
                }

                when (startLoop?.parameterCount) {
                    1 -> startLoop.invoke(controller, configJson)
                    2 -> startLoop.invoke(controller, configJson, tunFd)
                    else -> return CoreStartResult.Failed("Метод startLoop не найден в libv2ray.aar")
                }

                activeController = controller
                activeEngineType = CoreBinaryType.LIBV2RAY
                return CoreStartResult.Running(
                    CoreBinaryType.LIBV2RAY,
                    "Туннель активен (libv2ray.aar • FD $tunFd)"
                )
            }

            // Legacy API fallback: Libv2ray.newV2RayPoint(...)
            val newPointMethod = libClass.methods.firstOrNull {
                it.name == "newV2RayPoint" && it.parameterCount >= 1
            }
            if (newPointMethod != null) {
                val handlerType = newPointMethod.parameterTypes[0]
                val proxy = Proxy.newProxyInstance(handlerType.classLoader, arrayOf(handlerType)) { _, method, _ ->
                    when (method.returnType) {
                        java.lang.Long.TYPE -> 0L
                        java.lang.Integer.TYPE -> 0
                        else -> null
                    }
                }
                val args = arrayOfNulls<Any?>(newPointMethod.parameterCount)
                args[0] = proxy
                if (args.size > 1) args[1] = false
                val point = newPointMethod.invoke(null, *args)
                    ?: return CoreStartResult.Failed("newV2RayPoint вернул null")

                point.javaClass.methods.firstOrNull { it.name == "setConfigureFileContent" }
                    ?.invoke(point, configJson)
                point.javaClass.methods.firstOrNull { it.name == "runLoop" }
                    ?.invoke(point, false)

                activeController = point
                activeEngineType = CoreBinaryType.LIBV2RAY
                return CoreStartResult.Running(
                    CoreBinaryType.LIBV2RAY,
                    "Туннель активен (V2RayPoint • FD $tunFd)"
                )
            }

            CoreStartResult.Failed("Неизвестный API libv2ray.aar")
        }.getOrElse { ex ->
            Log.e(TAG, "Failed to start libv2ray", ex)
            CoreStartResult.Failed("Ошибка запуска libv2ray: ${ex.message ?: ex.javaClass.simpleName}")
        }
    }

    private fun startLibxray(configJson: String, tunFd: Int, assetsDir: File): CoreStartResult {
        return runCatching {
            val clazz = findClass("go.libxray.Libxray") ?: findClass("libxray.Libxray")
                ?: return CoreStartResult.Failed("Класс Libxray не найден")

            val runJson = clazz.methods.firstOrNull {
                it.name.equals("runXrayFromJSON", ignoreCase = true) && it.parameterCount == 2
            }
            if (runJson != null) {
                runJson.invoke(null, assetsDir.absolutePath, configJson)
                activeController = clazz
                activeEngineType = CoreBinaryType.LIBXRAY
                return CoreStartResult.Running(
                    CoreBinaryType.LIBXRAY,
                    "Туннель активен (libxray.aar • FD $tunFd)"
                )
            }

            val runSimple = clazz.methods.firstOrNull {
                it.name.equals("runXray", ignoreCase = true) && it.parameterCount == 1
            }
            if (runSimple != null) {
                runSimple.invoke(null, configJson)
                activeController = clazz
                activeEngineType = CoreBinaryType.LIBXRAY
                return CoreStartResult.Running(
                    CoreBinaryType.LIBXRAY,
                    "Туннель активен (libxray.aar • FD $tunFd)"
                )
            }

            CoreStartResult.Failed("Метод runXrayFromJSON не найден в libxray.aar")
        }.getOrElse { ex ->
            Log.e(TAG, "Failed to start libxray", ex)
            CoreStartResult.Failed("Ошибка запуска libxray: ${ex.message ?: ex.javaClass.simpleName}")
        }
    }

    /**
     * Queries real cumulative downlink/uplink bytes directly from libv2ray.aar when available.
     * Returns Pair(downlinkBytes, uplinkBytes) or null if unsupported by the active core.
     */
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
        }.onFailure {
            Log.w(TAG, "Error stopping core", it)
        }
        activeController = null
        activeEngineType = CoreBinaryType.NONE
    }

    private fun prepareGeoAssets(): File {
        val targetDir = File(context.filesDir, "xray_assets").apply { mkdirs() }
        val assetFiles = listOf("geoip.dat", "geosite.dat")
        assetFiles.forEach { fileName ->
            val outFile = File(targetDir, fileName)
            if (!outFile.exists()) {
                runCatching {
                    context.assets.open(fileName).use { input ->
                        outFile.outputStream().use { output -> input.copyTo(output) }
                    }
                }
            }
        }
        return targetDir
    }

    private fun hasClass(name: String): Boolean = findClass(name) != null

    private fun findClass(name: String): Class<*>? = runCatching { Class.forName(name) }.getOrNull()

    companion object {
        private const val TAG = "XrayEngineManager"
    }
}
