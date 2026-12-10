package io.github.sadami3066.sora.localmodel

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import io.github.sadami3066.sora.data.log.AppLog
import io.github.sadami3066.sora.data.log.LogEvent
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

/** 本地模型功能的进程级入口：文件、下载器、引擎与服务状态。 */
object LocalModelManager {

    private const val PREFS = "local_model_service"
    private const val KEY_PORT = "port"

    @Volatile private var initialized = false
    private lateinit var appContext: Context
    private lateinit var prefs: android.content.SharedPreferences

    lateinit var store: LocalModelStore
        private set
    lateinit var downloader: ModelDownloader
        private set

    val engine: LlamaEngineLite get() = LlamaEngineLite.shared
    val serverRunning = MutableStateFlow(false)
    val serverPort = MutableStateFlow(OpenAiCompatServer.DEFAULT_PORT)
    val lastError = MutableStateFlow<String?>(null)

    @Volatile private var server: OpenAiCompatServer? = null
    @Volatile private var loadedModelId: String? = null

    fun initialize(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            appContext = context.applicationContext
            prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            store = LocalModelStore(appContext)
            downloader = ModelDownloader(store.rootDir)
            serverPort.value = prefs.getInt(KEY_PORT, OpenAiCompatServer.DEFAULT_PORT)
            initialized = true
        }
    }

    fun requireInitialized() {
        check(initialized) { "LocalModelManager 未初始化" }
    }

    fun setPort(port: Int): Boolean {
        if (port !in 1024..65535) return false
        prefs.edit().putInt(KEY_PORT, port).apply()
        serverPort.value = port
        return true
    }

    fun startService(context: Context) {
        val intent = Intent(context, LocalModelService::class.java)
            .setAction(LocalModelService.ACTION_START)
        ContextCompat.startForegroundService(context, intent)
    }

    fun stopService(context: Context) {
        context.stopService(Intent(context, LocalModelService::class.java))
    }

    /** 加载当前激活模型并启动回环 HTTP 服务；重复调用幂等。 */
    suspend fun serveActive(): Result<Int> = withContext(Dispatchers.IO) {
        requireInitialized()
        val modelId = store.activeModelId.value
            ?: return@withContext Result.failure(LlamaEngineException("没有选择当前模型"))
        val spec = ModelCatalog.find(modelId)
            ?: return@withContext Result.failure(LlamaEngineException("未知模型：$modelId"))
        if (!store.isInstalled(spec)) {
            return@withContext Result.failure(LlamaEngineException("模型文件未下载完成"))
        }
        if (loadedModelId != spec.id || !engine.isReady) {
            val loaded = engine.load(
                path = store.modelFile(spec).absolutePath,
                config = LoadConfig(
                    contextLength = spec.contextLength.coerceAtMost(8192),
                    threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4),
                ),
            )
            if (loaded.isFailure) {
                val message = loaded.exceptionOrNull()?.message ?: "模型加载失败"
                lastError.value = message
                return@withContext Result.failure(LlamaEngineException(message))
            }
            loadedModelId = spec.id
        }
        val existing = server
        if (existing?.isRunning == true) {
            serverRunning.value = true
            return@withContext Result.success(existing.boundPort)
        }
        val created = OpenAiCompatServer(engine, { store.activeModelId.value ?: spec.id })
        return@withContext try {
            created.start(serverPort.value)
            server = created
            loadedModelId = spec.id
            lastError.value = null
            serverRunning.value = true
            Result.success(created.boundPort)
        } catch (error: Exception) {
            val message = "端口 ${serverPort.value} 无法监听：${error.message ?: error.javaClass.simpleName}"
            lastError.value = message
            AppLog.error(
                LogEvent.Module.ENG,
                "XHT-ENG-0106",
                "本地 OpenAI 服务启动失败",
                mapOf("端口" to serverPort.value.toString()),
                throwable = error,
            )
            Result.failure(LlamaEngineException(message))
        }
    }

    fun stopServing() {
        runCatching { server?.stop() }
        server = null
        serverRunning.value = false
    }

    /** 删除模型时调用：若是当前模型则停服并卸载。 */
    suspend fun onModelDeleted(modelId: String) {
        if (store.activeModelId.value == modelId) {
            stopServing()
            engine.unload()
            loadedModelId = null
            store.setActive(null)
        }
    }

    fun modelFile(spec: ModelCatalog.Spec): File = store.modelFile(spec)
}
