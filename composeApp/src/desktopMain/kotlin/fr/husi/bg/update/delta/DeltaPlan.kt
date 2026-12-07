/*
 * Copyright (c) 2026 Elie Gambache
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package fr.husi.bg.update.delta

internal enum class OperationKind {
    /** Read from the artifact already on disk; [Operation.start] is an offset in the old file. */
    COPY,

    /** Fetch with a ranged request; [Operation.start] is an offset in the new file. */
    DOWNLOAD,
}

/** A contiguous range of the new artifact, `[start, end)`, and how to obtain it. */
internal data class Operation(
    val kind: OperationKind,
    val start: Long,
    val end: Long,
) {
    val length: Long get() = end - start
}

/**
 * Turns a pair of block maps into the list of copy/download operations that assembles the new
 * artifact. Adjacent operations of the same kind are coalesced into single ranges.
 */
internal object DeltaPlan {
    fun compute(
        old: BlockMap,
        new: BlockMap,
    ): List<Operation> {
        val newEntry = new.files.first()
        val index = OldBlockIndex(counterpartOf(newEntry, old, new))
        val operations = ArrayList<Operation>()
        var newOffset = newEntry.offset

        for (i in newEntry.checksums.indices) {
            val size = newEntry.sizes[i]
            val oldOffset = index.offsetOf(newEntry.checksums[i], size)
            if (oldOffset == null) {
                addOrExtend(operations, OperationKind.DOWNLOAD, newOffset, size)
            } else {
                addOrExtend(operations, OperationKind.COPY, oldOffset, size)
            }
            newOffset += size
        }

        if (operations.isEmpty()) {
            throw DeltaUnavailableException("Block map describes an empty artifact")
        }
        return operations
    }

    private fun counterpartOf(
        newEntry: BlockMapFile,
        old: BlockMap,
        new: BlockMap,
    ): BlockMapFile {
        if (old.version != new.version) {
            throw DeltaUnavailableException("Block map versions differ (${old.version} vs ${new.version})")
        }
        return old.files.firstOrNull { it.name == newEntry.name }
            ?: throw DeltaUnavailableException("Old block map has no entry named '${newEntry.name}'")
    }

    fun downloadSize(operations: List<Operation>): Long =
        operations.filter { it.kind == OperationKind.DOWNLOAD }.sumOf { it.length }

    fun copySize(operations: List<Operation>): Long =
        operations.filter { it.kind == OperationKind.COPY }.sumOf { it.length }

    fun reuseRatio(operations: List<Operation>): Double {
        val total = operations.sumOf { it.length }
        if (total <= 0L) {
            return 0.0
        }
        return copySize(operations).toDouble() / total.toDouble()
    }

    private fun addOrExtend(
        operations: MutableList<Operation>,
        kind: OperationKind,
        start: Long,
        size: Long,
    ) {
        val last = operations.lastOrNull()
        if (last != null && last.kind == kind && last.end == start) {
            operations[operations.lastIndex] = last.copy(end = last.end + size)
        } else {
            operations += Operation(kind, start, start + size)
        }
    }

    private class OldBlockIndex(
        entry: BlockMapFile,
    ) {
        private val offsets = HashMap<String, Long>(entry.checksums.size)
        private val sizes = HashMap<String, Long>(entry.checksums.size)

        init {
            var offset = entry.offset
            for (i in entry.checksums.indices) {
                val checksum = entry.checksums[i]
                if (!sizes.containsKey(checksum)) {
                    offsets[checksum] = offset
                    sizes[checksum] = entry.sizes[i]
                }
                offset += entry.sizes[i]
            }
        }

        fun offsetOf(
            checksum: String,
            size: Long,
        ): Long? = offsets[checksum]?.takeIf { sizes[checksum] == size }
    }
}
