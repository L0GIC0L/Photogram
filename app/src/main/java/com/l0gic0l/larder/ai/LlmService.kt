package com.l0gic0l.larder.ai

import android.content.Context
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import com.l0gic0l.larder.data.SettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface LlmState {
    data object NotInstalled : LlmState
    data object Idle : LlmState
    data object Loading : LlmState
    data class Ready(val modelName: String, val backend: String) : LlmState
    data class Error(val message: String) : LlmState
}

/**
 * Owns the LiteRT-LM engine. The model is loaded lazily on first use and kept warm;
 * one request at a time (the engine is single-session on phones).
 */
open class LlmService(
    private val context: Context,
    private val settings: SettingsStore,
    private val models: ModelManager,
) {
    private val lock = Mutex()
    private var engine: Engine? = null
    private var loadedKey: String? = null

    private val _state = MutableStateFlow<LlmState>(LlmState.Idle)
    val state: StateFlow<LlmState> = _state

    open suspend fun isAvailable(): Boolean {
        val s = settings.current()
        val opt = ModelCatalog.byId(s.modelId) ?: return false
        return s.useAi && models.isInstalled(opt)
    }

    private suspend fun ensureEngine(): Engine = withContext(Dispatchers.Default) {
        val s = settings.current()
        val opt = ModelCatalog.byId(s.modelId)?.takeIf { models.isInstalled(it) }
            ?: models.installed().firstOrNull()
            ?: run { _state.value = LlmState.NotInstalled; error("No AI model downloaded yet") }
        val key = "${opt.id}|${s.useGpu}"
        engine?.let { if (loadedKey == key) return@withContext it }
        engine?.close(); engine = null
        _state.value = LlmState.Loading
        val path = models.file(opt).absolutePath
        val attempts = if (s.useGpu) listOf<Pair<String, () -> Backend>>("GPU" to { Backend.GPU() }, "CPU" to { Backend.CPU() })
        else listOf("CPU" to { Backend.CPU() })
        var lastError: Throwable? = null
        for ((label, backend) in attempts) {
            try {
                val e = Engine(
                    EngineConfig(
                        modelPath = path,
                        backend = backend(),
                        maxNumTokens = 4096,
                        cacheDir = context.cacheDir.absolutePath,
                    )
                )
                e.initialize()
                engine = e
                loadedKey = key
                _state.value = LlmState.Ready(opt.name, label)
                return@withContext e
            } catch (t: Throwable) {
                Log.w("Larder", "Engine init on $label failed", t)
                lastError = t
            }
        }
        _state.value = LlmState.Error(lastError?.message ?: "Could not load model")
        throw lastError ?: IllegalStateException("Could not load model")
    }

    private fun config(system: String, temperature: Double) = ConversationConfig(
        systemInstruction = Contents.of(system),
        samplerConfig = SamplerConfig(topK = 40, topP = 0.95, temperature = temperature, seed = 7),
        thinkingConfig = ThinkingConfig(enableThinking = false),
    )

    /** The conversation currently generating, so it can be stopped from another thread. */
    @Volatile private var active: Conversation? = null

    /**
     * One-shot completion, capped at [maxTokens] of output.
     *
     * Cancelling the calling coroutine stops the native generation (via cancelProcess) and waits
     * for it to unwind, so no model work keeps running behind the user's back.
     */
    open suspend fun complete(system: String, prompt: String, temperature: Double = 0.1, maxTokens: Int? = null): String = lock.withLock {
        val e = ensureEngine()
        val conv = e.createConversation(config(system, temperature))
        active = conv
        try {
            coroutineScope {
                val work = async(Dispatchers.Default) { conv.sendMessage(prompt, emptyMap(), null, null, null, maxTokens) }
                try {
                    cleanup(text(work.await()))
                } catch (c: CancellationException) {
                    runCatching { conv.cancelProcess() }
                    throw c
                }
            }
        } finally {
            active = null
            conv.close()
        }
    }

    /** Stops whatever the model is generating right now; the caller sees an error and falls back. */
    fun cancelCurrent() {
        runCatching { active?.cancelProcess() }
    }

    /** Streaming completion for chat. Emits the full text so far each time. */
    fun stream(system: String, history: List<Pair<String, String>>, prompt: String): Flow<String> = flow {
        lock.withLock {
            val e = ensureEngine()
            val conv: Conversation = e.createConversation(
                ConversationConfig(
                    systemInstruction = Contents.of(system),
                    initialMessages = history.flatMap { (u, a) -> listOf(Message.user(u), Message.model(a)) },
                    samplerConfig = SamplerConfig(topK = 40, topP = 0.95, temperature = 0.6, seed = 7),
                    thinkingConfig = ThinkingConfig(enableThinking = false),
                )
            )
            conv.use {
                val sb = StringBuilder()
                it.sendMessageAsync(prompt).collect { chunk ->
                    sb.append(text(chunk))
                    emit(cleanup(sb.toString()))
                }
            }
        }
    }.flowOn(Dispatchers.Default)

    fun release() {
        engine?.close(); engine = null; loadedKey = null
        _state.value = LlmState.Idle
    }

    private fun text(m: Message): String =
        m.contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }

    private fun cleanup(s: String): String =
        s.replace(Regex("(?s)<think>.*?</think>"), "").replace("<think>", "").trim()
}
