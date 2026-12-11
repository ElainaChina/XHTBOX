package io.github.sadami3066.sora.localmodel

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import io.github.sadami3066.sora.R
import io.github.sadami3066.sora.data.CustomProviderEntry
import io.github.sadami3066.sora.data.CustomProviderModel
import io.github.sadami3066.sora.data.CustomProviderStore
import io.github.sadami3066.sora.data.log.AppLog
import io.github.sadami3066.sora.data.log.LogEvent
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** 本地模型功能的进程级入口：文件、下载器、引擎与服务状态。 */
object LocalModelManager {

    /** 对话侧本地服务商 id：写入 CustomProviderStore，使对话模型列表可选本地模型。 */
    const val LOCAL_PROVIDER_ID = "local"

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

    /** 当前已加载模型用的线程数，用于「速度档位」变更后判断是否需要重载。 */
    @Volatile private var loadedThreads: Int = -1

    private val registrationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** 由 AppGraph 启动后注入：服务/激活状态变化后刷新 ProviderCatalog。 */
    @Volatile var catalogRefresher: (suspend () -> Unit)? = null

    /** 由 DataGraph 注入：本地服务商条目的持久化位置（models.json）。 */
    @Volatile private var providerStore: CustomProviderStore? = null

    fun initialize(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            appContext = context.applicationContext
            prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            store = LocalModelStore(appContext)
            downloader = ModelDownloader(store.rootDir)
            LocalChatPrefs.initialize(appContext)
            serverPort.value = prefs.getInt(KEY_PORT, OpenAiCompatServer.DEFAULT_PORT)
            initialized = true
        }
    }

    fun requireInitialized() {
        check(initialized) { "LocalModelManager 未初始化" }
    }

    /** 注入服务商持久化位置（models.json）。 */
    fun attachProviderStore(store: CustomProviderStore) {
        providerStore = store
    }

    /** 进程启动后调用：前台服务不随进程存续，清理上次会话遗留的本地服务商条目。 */
    fun removeStaleProviderEntry() {
        if (serverRunning.value) return
        registrationScope.launch { removeLocalProvider() }
    }

    /** 服务可用时把本地端点注册为对话服务商（OpenAI 兼容协议，指向应用进程内部）。 */
    private suspend fun upsertLocalProvider(spec: ModelCatalog.Spec) {
        val store = providerStore ?: return
        runCatching {
            store.saveEntry(
                CustomProviderEntry(
                    id = LOCAL_PROVIDER_ID,
                    name = appContext.getString(R.string.local_model_title),
                    api = "openai-completions",
                    baseUrl = "http://127.0.0.1:${serverPort.value}/v1",
                    apiKey = "local",
                    models = listOf(CustomProviderModel(id = spec.id, name = spec.displayName)),
                ),
            )
            catalogRefresher?.invoke()
        }.onFailure { error ->
            AppLog.warn(
                LogEvent.Module.ENG,
                "XHT-ENG-0107",
                "本地模型服务商注册失败",
                mapOf("模型" to spec.id),
                throwable = error,
            )
        }
    }

    private suspend fun removeLocalProvider() {
        val store = providerStore ?: return
        if (store.entries.value.none { it.id == LOCAL_PROVIDER_ID }) return
        runCatching {
            store.delete(LOCAL_PROVIDER_ID)
            catalogRefresher?.invoke()
        }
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

    /**
     * 对话发送前调用：确保本地模型前台服务已运行（镜像 IRIDIS ensureLoaded 语义）。
     * 已运行立即返回 true；否则拉起服务并等待 [serverRunning] 变为运行中，超时返回 false。
     */
    suspend fun ensureRunning(context: Context, timeoutMs: Long = 15_000): Boolean {
        if (serverRunning.value) return true
        startService(context)
        return withTimeoutOrNull(timeoutMs) {
            serverRunning.first { it }
            true
        } ?: false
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
        // 速度档位 = 允许多少线程跑推理（参照 IRIDIS 的资源档位语义），切换后需重载生效。
        val threads = LocalChatPrefs.speed.value.threads()
        if (loadedModelId != spec.id || !engine.isReady || loadedThreads != threads) {
            val contextLength = preflightContextLength(spec)
                ?: return@withContext Result.failure(
                    LlamaEngineException("内存不足，无法加载模型（预检未通过）"),
                )
            val loaded = engine.load(
                path = store.modelFile(spec).absolutePath,
                config = LoadConfig(
                    contextLength = contextLength,
                    threads = threads,
                ),
            )
            if (loaded.isFailure) {
                val message = loaded.exceptionOrNull()?.message ?: "模型加载失败"
                lastError.value = message
                return@withContext Result.failure(LlamaEngineException(message))
            }
            loadedModelId = spec.id
            loadedThreads = threads
        }
        val existing = server
        if (existing?.isRunning == true) {
            serverRunning.value = true
            upsertLocalProvider(spec)
            return@withContext Result.success(existing.boundPort)
        }
        val created = OpenAiCompatServer(engine, { store.activeModelId.value ?: spec.id })
        return@withContext try {
            created.start(serverPort.value)
            server = created
            loadedModelId = spec.id
            lastError.value = null
            serverRunning.value = true
            upsertLocalProvider(spec)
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
        loadedThreads = -1
        registrationScope.launch { removeLocalProvider() }
    }

    /**
     * 速度档位变化后调用：已加载模型且当前没有在生成时，卸载并按新线程数重载；
     * 正在生成时不动它（下次 [serveActive] 会因线程数不符自动重载）。
     */
    fun applySpeedChange() {
        if (!serverRunning.value) return
        if (engine.isBusy) {
            AppLog.info(
                LogEvent.Module.ENG,
                "XHT-ENG-0110",
                "速度档位已改，生成中暂不重载",
                mapOf("档位" to LocalChatPrefs.speed.value.name),
            )
            return
        }
        registrationScope.launch {
            val previous = loadedThreads
            runCatching {
                engine.unload()
                loadedModelId = null
                loadedThreads = -1
                serveActive()
            }.onSuccess {
                AppLog.info(
                    LogEvent.Module.ENG,
                    "XHT-ENG-0111",
                    "速度档位已生效",
                    mapOf(
                        "档位" to LocalChatPrefs.speed.value.name,
                        "线程" to "${previous}→${loadedThreads}",
                    ),
                )
            }.onFailure { error ->
                AppLog.warn(
                    LogEvent.Module.ENG,
                    "XHT-SYS-0303",
                    "速度档位重载失败",
                    mapOf("档位" to LocalChatPrefs.speed.value.name),
                    throwable = error,
                )
            }
        }
    }

    /**
     * 内存预检（镜像 IRIDIS MemoryPreflight 精简版）：按「模型文件字节 ×1.4 +
     * 上下文 token ×64KB（KV 粗估）」估算需求，可用内存不足时把上下文按
     * 8192 → 4096 → 2048 逐级降档；降到 2048 仍不足则返回 null，走加载失败路径。
     */
    private fun preflightContextLength(spec: ModelCatalog.Spec): Int? {
        val manager = appContext.getSystemService(ActivityManager::class.java)
            ?: return spec.contextLength.coerceAtMost(8192)
        val memoryInfo = ActivityManager.MemoryInfo().also { manager.getMemoryInfo(it) }
        val availableBytes = memoryInfo.availMem
        val modelFile = store.modelFile(spec)
        val modelBytes = maxOf(modelFile.length(), spec.sizeBytes)
        val requested = spec.contextLength.coerceAtMost(8192)
        for (candidate in listOf(requested, 4096, 2048).distinct()) {
            val neededBytes = (modelBytes * 1.4).toLong() + candidate * 64_000L
            if (neededBytes <= availableBytes) {
                if (candidate < requested) {
                    AppLog.info(
                        LogEvent.Module.SYS,
                        "XHT-SYS-0405",
                        "内存预检：上下文降档",
                        mapOf("原值" to requested.toString(), "调整" to candidate.toString()),
                    )
                }
                return candidate
            }
        }
        AppLog.error(
            LogEvent.Module.SYS,
            "XHT-SYS-0507",
            "内存预检未通过",
            mapOf(
                "模型" to spec.id,
                "可用内存" to availableBytes.toString(),
                "最低需求" to ((modelBytes * 1.4).toLong() + 2048 * 64_000L).toString(),
            ),
        )
        return null
    }

    /** 删除模型时调用：若是当前模型则停服并卸载。 */
    suspend fun onModelDeleted(modelId: String) {
        if (store.activeModelId.value == modelId) {
            stopServing()
            engine.unload()
            loadedModelId = null
            store.setActive(null)
            removeLocalProvider()
        }
    }

    fun modelFile(spec: ModelCatalog.Spec): File = store.modelFile(spec)
}
