package io.github.sadami3066.sora.ui.live2d

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File

/**
 * M4 口型双档（计划书 1.11.2 M4 第 3 条）：
 * 保底档 RMS 逐帧喂嘴开合；增强档音素级 AEIOU 权重。两档共用同一接口，增强档缺数据时回落保底档。
 */
data class Live2DVowelWeights(
    val a: Float = 0f,
    val i: Float = 0f,
    val u: Float = 0f,
    val e: Float = 0f,
    val o: Float = 0f,
) {
    fun clamped(): Live2DVowelWeights = Live2DVowelWeights(
        a = a.coerceIn(0f, 1f),
        i = i.coerceIn(0f, 1f),
        u = u.coerceIn(0f, 1f),
        e = e.coerceIn(0f, 1f),
        o = o.coerceIn(0f, 1f),
    )
}

/**
 * Live2D 双通道控制器（动作 / 口型互不覆盖）：
 * - 动作通道：playMotion / playExpression，模型动作默认不接管嘴部参数（glue 每帧回写口型通道）；
 * - 口型通道：setMouthOpen（RMS 保底档，60Hz 逐帧喂）与 setVowelWeights（增强档，40ms 更新 + 120ms lerp）。
 * M5 音频流接入后直接调用本类，界面层只负责挂载与档位切换。
 */
class Live2DController internal constructor(private val webView: WebView) {

    fun load(modelRelativePath: String) {
        evaluate("soraLive2D.load(${jsString(modelRelativePath)})")
    }

    fun playMotion(group: String = "") {
        evaluate("soraLive2D.motion(${jsString(group)})")
    }

    fun playExpression(name: String) {
        evaluate("soraLive2D.expression(${jsString(name)})")
    }

    /** 保底档：0f..1f 的嘴部开合（RMS 包络 60Hz 逐帧调用）。 */
    fun setMouthOpen(open: Float) {
        evaluate("soraLive2D.mouth(${formatFloat(open.coerceIn(0f, 1f))})")
    }

    /** 增强档：音素级 AEIOU 权重；无有效数据时调用 [setMouthOpen] 回落保底档。 */
    fun setVowelWeights(weights: Live2DVowelWeights) {
        val clean = weights.clamped()
        evaluate(
            "soraLive2D.vowel(${formatFloat(clean.a)},${formatFloat(clean.i)},${formatFloat(clean.u)}," +
                "${formatFloat(clean.e)},${formatFloat(clean.o)})",
        )
    }

    private fun evaluate(script: String) {
        runCatching { webView.evaluateJavascript("try{$script}catch(e){SoraLive2DBridge.onError(String(e))}", null) }
    }

    private fun jsString(value: String): String {
        val escaped = value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "")
        return "\"$escaped\""
    }

    private fun formatFloat(value: Float): String = String.format(java.util.Locale.US, "%.4f", value)
}

/**
 * Live2D 渲染 WebView：胶水页自写入（loadDataWithBaseURL），脚本与模型都来自应用私有目录，
 * 全程可离线，不加载任何远程资源；渲染库缺失时只显示缺失提示，不注入脚本。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun Live2DRendererView(
    rootDir: File,
    modelRelativePath: String?,
    vendorReady: Boolean,
    modifier: Modifier = Modifier,
    onReady: () -> Unit = {},
    onError: (String) -> Unit = {},
    onControllerReady: (Live2DController) -> Unit = {},
) {
    val baseUrl = remember(rootDir) {
        val uri = rootDir.toURI().toString()
        if (uri.endsWith("/")) uri else "$uri/"
    }
    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                setBackgroundColor(AndroidColor.TRANSPARENT)
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = false
                    allowFileAccess = true
                    allowContentAccess = false
                    @Suppress("DEPRECATION")
                    allowFileAccessFromFileURLs = true
                    @Suppress("DEPRECATION")
                    allowUniversalAccessFromFileURLs = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    mediaPlaybackRequiresUserGesture = false
                    setSupportZoom(false)
                    builtInZoomControls = false
                    displayZoomControls = false
                }
                addJavascriptInterface(
                    Live2DBridge(
                        readyCallback = { post { onReady() } },
                        errorCallback = { message -> post { onError(message) } },
                    ),
                    "SoraLive2DBridge",
                )
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

                    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                        if (request.isForMainFrame) onError(error.description?.toString().orEmpty())
                    }

                    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail?): Boolean {
                        onError("render_process_gone")
                        return true
                    }
                }
                tag = ""
                onControllerReady(Live2DController(this))
            }
        },
        update = { view ->
            val key = when {
                !vendorReady -> "vendor_missing"
                modelRelativePath == null -> "no_model"
                else -> "model:$modelRelativePath"
            }
            if (view.tag == key) return@AndroidView
            view.tag = key
            when {
                !vendorReady -> view.loadDataWithBaseURL(
                    baseUrl,
                    placeholderHtml("Live2D 渲染库未安装"),
                    "text/html",
                    "utf-8",
                    null,
                )

                modelRelativePath == null -> view.loadDataWithBaseURL(
                    baseUrl,
                    placeholderHtml("尚未挂载 Live2D 模型"),
                    "text/html",
                    "utf-8",
                    null,
                )

                else -> view.loadDataWithBaseURL(
                    baseUrl,
                    glueHtml(modelRelativePath),
                    "text/html",
                    "utf-8",
                    null,
                )
            }
        },
    )
}

/** 供 WebView 回调的桥（只暴露两个无参/单参方法，不暴露文件系统能力）。 */
private class Live2DBridge(
    private val readyCallback: () -> Unit,
    private val errorCallback: (String) -> Unit,
) {
    @JavascriptInterface
    fun onReady() = readyCallback()

    @JavascriptInterface
    fun onError(message: String) = errorCallback(message.take(400))
}

private fun placeholderHtml(message: String): String = """
<!doctype html>
<html><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1">
<style>
html,body{margin:0;height:100%;background:transparent;overflow:hidden;font-family:sans-serif}
.center{height:100%;display:flex;align-items:center;justify-content:center;color:#8a8f98;font-size:14px;text-align:center;padding:24px}
</style></head>
<body><div class="center">${escapeHtml(message)}</div></body></html>
""".trimIndent()

private fun escapeHtml(value: String): String = value
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")

/**
 * 胶水页：pixi.js 6.5.10 + pixi-live2d-display 0.4.0 统一入口 [PIXI.live2d.Live2DModel]。
 * 动作通道走 model.motion，口型通道在 ticker 每帧回写 ParamMouthOpenY / ParamMouthForm，
 * 因此动作默认 skipMouthOpen，双通道互不覆盖；增强档 40ms 更新、120ms lerp。
 */
private fun glueHtml(modelRelativePath: String): String = """
<!doctype html>
<html><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1">
<style>html,body{margin:0;height:100%;background:transparent;overflow:hidden}canvas{display:block}</style>
<script src="vendor/live2dcubismcore.js"></script>
<script src="vendor/pixi.min.js"></script>
<script src="vendor/pixi-live2d-display.min.js"></script>
</head><body>
<script>
(function(){
  var state = {
    app: null,
    model: null,
    mouth: { mode: 'rms', open: 0, target: 0, form: 0, formTarget: 0, last: 0 }
  };
  function fail(message){ try{ SoraLive2DBridge.onError(String(message)); }catch(e){} }
  window.addEventListener('error', function(event){ fail(event.message || event); });
  function app(){
    if (state.app) return state.app;
    state.app = new PIXI.Application({transparent:true, antialias:true, autoStart:true, resizeTo:window});
    document.body.appendChild(state.app.view);
    state.app.ticker.add(function(){ applyMouth(); });
    return state.app;
  }
  function applyMouth(){
    if (!state.model) return;
    var now = performance.now();
    var last = state.mouth.last || now;
    state.mouth.last = now;
    var delta = Math.max(1, now - last);
    var alpha = Math.min(1, delta / 120);
    state.mouth.open += (state.mouth.target - state.mouth.open) * alpha;
    state.mouth.form += (state.mouth.formTarget - state.mouth.form) * alpha;
    try {
      var core = state.model.internalModel.coreModel;
      core.setParameterValueById('ParamMouthOpenY', state.mouth.open);
      core.setParameterValueById('ParamMouthForm', state.mouth.form);
    } catch (e) { /* 部分模型无嘴部参数，忽略 */ }
  }
  function fit(model){
    var scale = Math.min(window.innerWidth / model.width, window.innerHeight / model.height);
    model.scale.set(scale);
    model.x = (window.innerWidth - model.width * scale) / 2;
    model.y = window.innerHeight - model.height * scale;
  }
  function load(url){
    try {
      var stage = app().stage;
      if (state.model) {
        stage.removeChild(state.model);
        try { state.model.destroy(); } catch (e) {}
        state.model = null;
      }
      PIXI.live2d.Live2DModel.from(url).then(function(model){
        state.model = model;
        stage.addChild(model);
        fit(model);
        window.addEventListener('resize', function(){ if (state.model) fit(state.model); });
        try { SoraLive2DBridge.onReady(); } catch (e) {}
      }).catch(function(error){ fail(error); });
    } catch (error) { fail(error); }
  }
  window.soraLive2D = {
    load: load,
    motion: function(group){
      if (!state.model) return;
      try { state.model.motion(group || ''); } catch (e) { fail(e); }
    },
    expression: function(name){
      if (!state.model) return;
      try { state.model.expression(name || ''); } catch (e) { fail(e); }
    },
    mouth: function(open){
      state.mouth.mode = 'rms';
      state.mouth.target = Math.max(0, Math.min(1, Number(open) || 0)) * 0.7;
      state.mouth.formTarget = 0;
    },
    vowel: function(a, i, u, e, o){
      state.mouth.mode = 'vowel';
      var open = Math.max(a || 0, Math.max(e || 0, o || 0));
      open = Math.pow(Math.min(1, open * 0.9), 0.7) * 0.7;
      var form = (a || 0) + (e || 0) - (i || 0) - (u || 0);
      state.mouth.target = Math.max(0, Math.min(0.7, open));
      state.mouth.formTarget = Math.max(-1, Math.min(1, form));
    }
  };
  var initial = ${jsStringLiteral(modelRelativePath)};
  if (initial) load(initial);
})();
</script>
</body></html>
""".trimIndent()

private fun jsStringLiteral(value: String): String =
    "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
