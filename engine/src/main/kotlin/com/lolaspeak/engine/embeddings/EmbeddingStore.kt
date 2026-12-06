package com.lolaspeak.engine.embeddings

import com.lolaspeak.engine.util.Hashing
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap

/** Persistent or in-memory storage of sentence vectors keyed by (model, text). */
interface EmbeddingStore {
    fun get(key: Long): FloatArray?
    fun putAll(entries: Map<Long, FloatArray>)

    companion object {
        fun key(modelId: String, text: String): Long = Hashing.fnv64(modelId + "\u0000" + text.trim().lowercase())
    }
}

class InMemoryEmbeddingStore : EmbeddingStore {
    private val map = ConcurrentHashMap<Long, FloatArray>()
    override fun get(key: Long) = map[key]
    override fun putAll(entries: Map<Long, FloatArray>) { map.putAll(entries) }
    val size get() = map.size

    /** Copy of all vectors, e.g. to persist vectors computed on device with [StaticEmbeddingFile]. */
    fun snapshot(): Map<Long, FloatArray> = HashMap(map)
}

/** Layered store: read-only precomputed vectors first, then a writable cache. */
class LayeredEmbeddingStore(private val readOnly: EmbeddingStore, private val writable: EmbeddingStore) : EmbeddingStore {
    override fun get(key: Long) = readOnly.get(key) ?: writable.get(key)
    override fun putAll(entries: Map<Long, FloatArray>) = writable.putAll(entries)
}

/**
 * Compact binary file of precomputed embeddings shipped in the APK, so static texts
 * (intent examples, topic descriptors) are never re-encoded on device.
 * Vectors are int8 quantized (values of normalized vectors lie in [-1, 1]).
 */
object StaticEmbeddingFile {
    private const val MAGIC = 0x4C534531 // "LSE1"

    fun write(out: OutputStream, modelId: String, vectors: Map<Long, FloatArray>) {
        val data = DataOutputStream(out.buffered())
        data.writeInt(MAGIC)
        data.writeUTF(modelId)
        val dim = vectors.values.firstOrNull()?.size ?: 0
        data.writeInt(dim)
        data.writeInt(vectors.size)
        for ((k, v) in vectors) {
            data.writeLong(k)
            var maxAbs = 1e-6f
            for (x in v) maxAbs = maxOf(maxAbs, kotlin.math.abs(x))
            data.writeFloat(maxAbs)
            val bytes = ByteArray(dim) { i -> Math.round(v[i] / maxAbs * 127f).coerceIn(-127, 127).toByte() }
            data.write(bytes)
        }
        data.flush()
    }

    /** Returns null when the file belongs to another model. */
    fun read(input: InputStream, expectedModelId: String): InMemoryEmbeddingStore? {
        val data = DataInputStream(input.buffered())
        if (data.readInt() != MAGIC) return null
        val model = data.readUTF()
        if (model != expectedModelId) return null
        val dim = data.readInt()
        val count = data.readInt()
        val store = InMemoryEmbeddingStore()
        val batch = HashMap<Long, FloatArray>(count)
        val buf = ByteArray(dim)
        repeat(count) {
            val key = data.readLong()
            val scale = data.readFloat()
            data.readFully(buf)
            batch[key] = FloatArray(dim) { i -> buf[i] * scale / 127f }
        }
        store.putAll(batch)
        return store
    }
}

/** Encoder decorator: cache lookups first, compute + remember otherwise. */
class CachingEncoder(private val delegate: SentenceEncoder, private val store: EmbeddingStore) : SentenceEncoder by delegate {
    private val recent = object : LinkedHashMap<String, FloatArray>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, FloatArray>?) = size > 256
    }

    override fun encode(text: String): FloatArray {
        synchronized(recent) { recent[text]?.let { return it } }
        val key = EmbeddingStore.key(delegate.modelId, text)
        val vec = store.get(key) ?: delegate.encode(text)
        synchronized(recent) { recent[text] = vec }
        return vec
    }

    /** Encodes static texts, persisting newly computed vectors in one batch. */
    fun warmUp(texts: Collection<String>): Int {
        val missing = HashMap<Long, FloatArray>()
        for (t in texts) {
            val key = EmbeddingStore.key(delegate.modelId, t)
            if (store.get(key) == null && key !in missing) missing[key] = delegate.encode(t)
        }
        if (missing.isNotEmpty()) store.putAll(missing)
        return missing.size
    }

    override fun close() = delegate.close()
}
