package world.phantasmal.psolib.cursor

import kotlin.math.min

abstract class AbstractWritableCursor
protected constructor(protected val offset: Int) : WritableCursor {
    override var position: Int = 0
        protected set

    override val bytesLeft: Int
        get() = size - position

    protected val absolutePosition: Int
        get() = offset + position

    override fun hasBytesLeft(): Boolean =
        bytesLeft > 0

    override fun seek(offset: Int): WritableCursor {
        require(offset in -position..bytesLeft) { "Offset $offset is out of bounds." }
        return seekStart(position + offset)
    }

    override fun seekStart(offset: Int): WritableCursor {
        require(offset in 0..size) { "Offset $offset is out of bounds." }

        position = offset
        return this
    }

    override fun seekEnd(offset: Int): WritableCursor {
        require(offset in 0..size) { "Offset $offset is out of bounds." }

        position = size - offset
        return this
    }

    override fun stringAscii(
        maxByteLength: Int,
        nullTerminated: Boolean,
        dropRemaining: Boolean,
    ): String =
        buildString {
            require(maxByteLength >= 0) { "Length $maxByteLength is out of bounds." }

            for (i in 0 until maxByteLength) {
                // Use Byte instead of UByte for better KJS perf.
                val codePoint = (byte().toInt() and 0xFF).toChar()

                if (nullTerminated && codePoint == '\u0000') {
                    if (dropRemaining) {
                        seek(maxByteLength - i - 1)
                    }

                    break
                }

                append(codePoint)
            }
        }

    override fun stringUtf16(
        maxByteLength: Int,
        nullTerminated: Boolean,
        dropRemaining: Boolean,
    ): String =
        buildString {
            require(maxByteLength >= 0) { "Length $maxByteLength is out of bounds." }

            val len = maxByteLength / 2

            for (i in 0 until len) {
                val codePoint = short().toInt().toChar()

                if (nullTerminated && codePoint == '\u0000') {
                    if (dropRemaining) {
                        seek(maxByteLength - 2 * i - 2)
                    }

                    break
                }

                append(codePoint)
            }
        }

    override fun writeUByteArray(array: UByteArray): WritableCursor {
        val len = array.size
        requireSize(len)

        for (i in 0 until len) {
            writeUByte(array[i])
        }

        return this
    }

    override fun writeUShortArray(array: UShortArray): WritableCursor {
        val len = array.size
        requireSize(len, 2)

        for (i in 0 until len) {
            writeUShort(array[i])
        }

        return this
    }

    override fun writeUIntArray(array: UIntArray): WritableCursor {
        val len = array.size
        requireSize(len, 4)

        for (i in 0 until len) {
            writeUInt(array[i])
        }

        return this
    }

    override fun writeByteArray(array: ByteArray): WritableCursor {
        val len = array.size
        requireSize(len)

        for (i in 0 until len) {
            writeByte(array[i])
        }

        return this
    }

    override fun writeIntArray(array: IntArray): WritableCursor {
        val len = array.size
        requireSize(len, 4)

        for (i in 0 until len) {
            writeInt(array[i])
        }

        return this
    }

    override fun writeCursor(other: Cursor): WritableCursor {
        val size = other.bytesLeft
        requireSize(size)

        for (i in 0 until size) {
            writeByte(other.byte())
        }

        return this
    }

    override fun writeStringAscii(str: String, byteLength: Int): WritableCursor {
        requireSize(byteLength)

        val len = min(byteLength, str.length)

        for (i in 0 until len) {
            // Latin-1 only; anything else can't be represented in one byte.
            val code = str[i].code
            writeByte(if (code <= 0xFF) code.toByte() else '?'.code.toByte())
        }

        val padLen = byteLength - len

        for (i in 0 until padLen) {
            writeByte(0)
        }

        return this
    }

    override fun writeStringUtf16(str: String, byteLength: Int): WritableCursor {
        requireSize(byteLength)

        val maxLen = byteLength / 2
        val len = min(maxLen, str.length)

        for (i in 0 until len) {
            writeShort(str[i].code.toShort())
        }

        val padLen = maxLen - len

        for (i in 0 until padLen) {
            writeShort(0)
        }

        return this
    }

    /**
     * Checks the element count before multiplication so byte lengths cannot overflow.
     */
    protected fun requireSize(size: Int, elementSize: Int = 1) {
        val left = bytesLeft

        require(size >= 0 && size <= left / elementSize) {
            "$size elements of $elementSize bytes required but only $left bytes available."
        }
    }
}
