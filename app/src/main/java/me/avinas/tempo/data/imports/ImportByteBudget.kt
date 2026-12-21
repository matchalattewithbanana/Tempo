package me.avinas.tempo.data.imports

import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream

internal class ImportByteLimitExceeded : IOException("Expanded import exceeds its byte limit")

/** Counts bytes actually read. The limit is inclusive, and exhaustion is sticky. */
internal class ImportByteBudget(private val maxBytes: Long) {
    init {
        require(maxBytes >= 0)
    }

    private var remaining = maxBytes
    private var exceeded = false

    fun readLength(requested: Int): Int {
        if (requested == 0) return 0
        if (exceeded) throw ImportByteLimitExceeded()
        if (remaining >= requested) return requested
        // One byte distinguishes exact EOF from a file that exceeds the inclusive limit.
        return remaining.toInt() + 1
    }

    fun consume(bytes: Int) {
        require(bytes >= 0)
        if (exceeded || bytes > remaining) {
            exceeded = true
            throw ImportByteLimitExceeded()
        }
        remaining -= bytes
    }
}

/** Bounds actual reads even when an input provider omits or misreports the size. */
internal class BudgetedImportStream(
    input: InputStream,
    maxBytes: Long,
    private val checkActive: () -> Unit = {}
) : FilterInputStream(input) {
    private val budget = ImportByteBudget(maxBytes)

    override fun read(): Int {
        checkActive()
        budget.readLength(1)
        return super.read().also { if (it >= 0) budget.consume(1) }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        checkActive()
        if (offset < 0 || length < 0 || offset > buffer.size - length) {
            throw IndexOutOfBoundsException()
        }
        return super.read(buffer, offset, budget.readLength(length)).also {
            if (it > 0) budget.consume(it)
        }
    }
}

/** Counts bytes from both selected members and member tails drained by the ZIP reader. */
internal class BudgetedImportZipStream(
    input: InputStream,
    maxExpandedBytes: Long,
    private val checkActive: () -> Unit = {}
) : ZipInputStream(input) {
    private val budget = ImportByteBudget(maxExpandedBytes)

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        checkActive()
        if (offset < 0 || length < 0 || offset > buffer.size - length) {
            throw IndexOutOfBoundsException()
        }
        val size = super.read(buffer, offset, budget.readLength(length))
        if (size > 0) budget.consume(size)
        return size
    }
}
