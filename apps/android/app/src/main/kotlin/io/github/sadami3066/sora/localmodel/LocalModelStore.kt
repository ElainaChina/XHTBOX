package io.github.sadami3066.sora.localmodel

import android.content.Context
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 本地模型文件与“当前激活模型”的持久化。 */
class LocalModelStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    val rootDir: File = File(context.applicationContext.filesDir, "models").apply { mkdirs() }

    private val _activeModelId = MutableStateFlow(prefs.getString(KEY_ACTIVE, null))
    val activeModelId: StateFlow<String?> = _activeModelId.asStateFlow()

    private val _installedIds = MutableStateFlow(scanInstalled())
    val installedIds: StateFlow<Set<String>> = _installedIds.asStateFlow()

    fun modelDir(spec: ModelCatalog.Spec): File = File(rootDir, spec.id)

    fun modelFile(spec: ModelCatalog.Spec): File = File(modelDir(spec), spec.fileName)

    fun isInstalled(spec: ModelCatalog.Spec): Boolean {
        val file = modelFile(spec)
        return file.isFile && file.length() == spec.sizeBytes
    }

    fun setActive(modelId: String?) {
        prefs.edit().apply {
            if (modelId == null) remove(KEY_ACTIVE) else putString(KEY_ACTIVE, modelId)
        }.apply()
        _activeModelId.value = modelId
        _installedIds.value = scanInstalled()
    }

    fun refresh() {
        _installedIds.value = scanInstalled()
    }

    fun delete(spec: ModelCatalog.Spec): Boolean {
        val removed = modelDir(spec).deleteRecursively()
        if (_activeModelId.value == spec.id) setActive(null) else refresh()
        return removed
    }

    private fun scanInstalled(): Set<String> =
        ModelCatalog.models.filter { spec ->
            val file = File(File(rootDir, spec.id), spec.fileName)
            file.isFile && file.length() == spec.sizeBytes
        }.map { it.id }.toSet()

    private companion object {
        const val PREFS = "local_models"
        const val KEY_ACTIVE = "active_model_id"
    }
}
