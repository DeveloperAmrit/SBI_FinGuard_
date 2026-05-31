package com.example.finguard.engine.ai

import android.content.Context
import android.util.Log
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Singleton responsible for loading and caching the TFLite MobileBERT model.
 *
 * Key behaviors:
 *  - Lazy loading: model is loaded on first [getInterpreter] call, not at app start.
 *  - Thread-safe: uses @Synchronized to prevent double-loading on concurrent calls.
 *  - Graceful degradation: if the model file is missing or corrupt, returns null
 *    so [MobileBertAnalyzer] falls through to the pure heuristic path.
 *  - Memory-mapped: uses MappedByteBuffer so the OS can swap the model in/out of
 *    RAM under memory pressure without crashing.
 */
object AiModelLoader {

    private const val TAG = "AiModelLoader"

    // Asset filenames — these must exist in app/src/main/assets/
    internal const val MODEL_ASSET   = "mobile_bert_int8.tflite"
    internal const val VOCAB_ASSET   = "mobile_bert_vocab.txt"

    // TFLite interpreter options
    private const val NUM_THREADS = 2  // balance speed vs battery

    @Volatile private var interpreter: Interpreter? = null
    @Volatile private var vocabLines: List<String>? = null

    private val isLoading = AtomicBoolean(false)
    private var loadAttempted = false

    /**
     * Returns the cached [Interpreter] (loading it on first call), or `null`
     * if the model file is absent or fails to load.
     *
     * This is a suspending call that may block briefly on first invocation while
     * the model file is memory-mapped from the APK's assets. Subsequent calls
     * return immediately from cache.
     *
     * @param context any [Context] — only used to access assets
     */
    @Synchronized
    fun getInterpreter(context: Context): Interpreter? {
        // Return cached instance if already loaded
        interpreter?.let { return it }

        // Don't retry on repeated failures (model file missing, corrupt, etc.)
        if (loadAttempted) return null

        loadAttempted = true

        return try {
            Log.i(TAG, "Loading MobileBERT TFLite model from assets/$MODEL_ASSET")
            val buffer = loadModelBuffer(context)
            val options = Interpreter.Options().apply {
                numThreads = NUM_THREADS
                // Use XNNPACK delegate for optimized CPU inference on modern ARMv8 chips
                setUseXNNPACK(true)
            }
            val created = Interpreter(buffer, options)
            interpreter = created
            Log.i(TAG, "MobileBERT model loaded successfully")
            created
        } catch (e: Exception) {
            Log.w(TAG, "Failed to load MobileBERT model (falling back to heuristic): ${e.message}")
            null
        }
    }

    /**
     * Returns the vocabulary list, loading it from assets on first call.
     * Each line in the vocab file is one WordPiece token.
     *
     * @param context any [Context]
     * @return list of vocab tokens (30,522 entries for BERT-Base), or empty list on error
     */
    @Synchronized
    fun getVocab(context: Context): List<String> {
        vocabLines?.let { return it }

        return try {
            val lines = context.assets.open(VOCAB_ASSET)
                .bufferedReader()
                .readLines()
            vocabLines = lines
            Log.i(TAG, "Vocabulary loaded: ${lines.size} tokens")
            lines
        } catch (e: Exception) {
            Log.w(TAG, "Failed to load vocab file: ${e.message}")
            emptyList()
        }
    }

    /**
     * Memory-maps the TFLite model file directly from the APK assets.
     *
     * mmap is the correct approach here because:
     *  1. TFLite internally needs a direct ByteBuffer (heap buffers are not supported)
     *  2. mmap lets the OS manage the model in the page cache, reducing RAM pressure
     *  3. The `aaptOptions { noCompress += "tflite" }` in build.gradle.kts ensures
     *     the file is stored uncompressed in the APK so mmap works correctly.
     */
    private fun loadModelBuffer(context: Context): MappedByteBuffer {
        val fileDescriptor = context.assets.openFd(MODEL_ASSET)
        val inputStream    = FileInputStream(fileDescriptor.fileDescriptor)
        val fileChannel    = inputStream.channel
        val startOffset    = fileDescriptor.startOffset
        val declaredLength = fileDescriptor.declaredLength
        return fileChannel.map(FileChannel.MapMode.READ_ONLY, startOffset, declaredLength)
    }

    /**
     * Releases the TFLite interpreter and frees native resources.
     * Should be called when the app goes to background for extended periods.
     */
    @Synchronized
    fun release() {
        interpreter?.close()
        interpreter = null
        vocabLines  = null
        loadAttempted = false
        Log.i(TAG, "MobileBERT model released")
    }
}
