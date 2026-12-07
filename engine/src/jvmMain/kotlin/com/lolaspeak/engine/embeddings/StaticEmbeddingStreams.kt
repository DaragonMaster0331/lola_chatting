package com.lolaspeak.engine.embeddings

import java.io.InputStream
import java.io.OutputStream

/** Stream helpers for JVM tools and tests. */
fun StaticEmbeddingFile.write(out: OutputStream, modelId: String, vectors: Map<Long, FloatArray>) = out.write(encode(modelId, vectors))

fun StaticEmbeddingFile.read(input: InputStream, expectedModelId: String): InMemoryEmbeddingStore? = decode(input.readBytes(), expectedModelId)
