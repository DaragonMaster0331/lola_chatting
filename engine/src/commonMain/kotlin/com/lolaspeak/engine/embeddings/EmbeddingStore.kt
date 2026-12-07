package com.lolaspeak.engine.embeddings

import com.lolaspeak.engine.util.Hashing
import kotlin.math.abs
import kotlin.math.roundToInt

/** Persistent or in-memory storage of sentence vectors keyed by (model, text). */
interface EmbeddingStore {
    fun get(key: Long): FloatArray?
    fun putAll(entries: Map<Long, FloatArray>)

    companion object {
        fun key(modelId: String, text: String): Long = Hashing.fnv64(modelId + "\u0000" + text.trim().lowercase())
    }
}

class InMemoryEmbeddingStore : EmbeddingStore {
    private val map = HashMap<Long, FloatArray>()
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

    /** Same layout as java.io.DataOutputStream: big-endian ints, a UTF-8 model id with a 2-byte length. */
    fun encode(modelId: String, vectors: Map<Long, FloatArray>): ByteArray {
        val dim = vectors.values.firstOrNull()?.size ?: 0
        val id = modelId.encodeToByteArray()
        val out = ByteWriter(4 + 2 + id.size + 8 + vectors.size * (8 + 4 + dim))
        out.int(MAGIC)
        out.short(id.size)
        out.bytes(id)
        out.int(dim)
        out.int(vectors.size)
        for ((k, v) in vectors) {
            out.long(k)
            var maxAbs = 1e-6f
            for (x in v) maxAbs = maxOf(maxAbs, abs(x))
            out.int(maxAbs.toRawBits())
            for (i in 0 until dim) out.byte((v[i] / maxAbs * 127f).roundToInt().coerceIn(-127, 127))
        }
        return out.result()
    }

    /** Returns null when the data belongs to another model or is truncated. */
    fun decode(bytes: ByteArray, expectedModelId: String): InMemoryEmbeddingStore? {
        val r = ByteReader(bytes)
        return try {
            if (r.int() != MAGIC) return null
            val model = r.bytes(r.short()).decodeToString()
            if (model != expectedModelId) return null
            val dim = r.int()
            val count = r.int()
            val batch = HashMap<Long, FloatArray>(count * 2)
            repeat(count) {
                val key = r.long()
                val scale = Float.fromBits(r.int())
                val v = FloatArray(dim)
                for (i in 0 until dim) v[i] = r.byte() * scale / 127f
                batch[key] = v
            }
            InMemoryEmbeddingStore().also { it.putAll(batch) }
        } catch (e: IndexOutOfBoundsException) {
            null
        }
    }

    private class ByteWriter(capacity: Int) {
        private val buf = ByteArray(capacity)
        private var pos = 0
        fun byte(v: Int) { buf[pos++] = v.toByte() }
        fun short(v: Int) { byte(v ushr 8); byte(v) }
        fun int(v: Int) { byte(v ushr 24); byte(v ushr 16); byte(v ushr 8); byte(v) }
        fun long(v: Long) { int((v ushr 32).toInt()); int(v.toInt()) }
        fun bytes(b: ByteArray) { b.copyInto(buf, pos); pos += b.size }
        fun result(): ByteArray = if (pos == buf.size) buf else buf.copyOf(pos)
    }

    private class ByteReader(private val buf: ByteArray) {
        private var pos = 0
        fun byte(): Int = buf[pos++].toInt()
        private fun u8(): Int = byte() and 0xFF
        fun short(): Int = (u8() shl 8) or u8()
        fun int(): Int = (u8() shl 24) or (u8() shl 16) or (u8() shl 8) or u8()
        fun long(): Long = (int().toLong() shl 32) or (int().toLong() and 0xFFFFFFFFL)
        fun bytes(n: Int): ByteArray = buf.copyOfRange(pos, pos + n).also { if (pos + n > buf.size) throw IndexOutOfBoundsException(); pos += n }
    }
}

/** Encoder decorator: cache lookups first, compute + remember otherwise. */
class CachingEncoder(private val delegate: SentenceEncoder, private val store: EmbeddingStore) : SentenceEncoder by delegate {
    /** Small LRU of recent texts (insertion-ordered map; a hit moves the entry to the end). */
    private val recent = LinkedHashMap<String, FloatArray>()

    override fun encode(text: String): FloatArray {
        recent.remove(text)?.let { recent[text] = it; return it }
        val key = EmbeddingStore.key(delegate.modelId, text)
        val vec = store.get(key) ?: delegate.encode(text)
        recent[text] = vec
        if (recent.size > 256) recent.remove(recent.keys.first())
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
