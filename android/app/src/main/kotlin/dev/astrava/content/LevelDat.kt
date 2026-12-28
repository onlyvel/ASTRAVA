package dev.astrava.content

import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.IOException

/** The facts ASTRA shows about a world, read from its `level.dat`. */
data class LevelInfo(
    val levelName: String? = null,
    val gameMode: String? = null,
    val lastPlayedUnix: Long? = null,
    /** Version of the game that last saved the world, such as `1.21.93`. */
    val gameVersion: String? = null
)

/**
 * Bedrock's `level.dat`: an 8 byte header followed by little-endian NBT. Only the
 * fields above are kept. A file that cannot be read gives an empty result, since
 * the world itself may still be fine.
 */
object LevelDat {
    private const val MAX_DEPTH = 32
    private const val MAX_LIST = 1_000_000

    fun parse(bytes: ByteArray): LevelInfo = try {
        val input = DataInputStream(ByteArrayInputStream(bytes))
        skip(input, 8)
        if (input.readUnsignedByte() != 10) LevelInfo() else {
            string(input)
            read(input)
        }
    } catch (_: IOException) {
        LevelInfo()
    }

    /** Walks the root compound, collecting the wanted values and skipping the rest. */
    private fun read(input: DataInputStream): LevelInfo {
        var found = LevelInfo()
        while (true) {
            val type = input.readUnsignedByte()
            if (type == 0) return found
            val name = string(input)
            when {
                name == "LevelName" && type == 8 -> found = found.copy(levelName = string(input))
                name == "GameType" && type == 3 -> found = found.copy(gameMode = modeName(int(input)))
                name == "LastPlayed" && type == 4 ->
                    found = found.copy(lastPlayedUnix = long(input).takeIf { it > 0 })
                name == "lastOpenedWithVersion" && type == 9 -> {
                    val itemType = input.readUnsignedByte()
                    val count = count(input)
                    if (itemType == 3) {
                        val parts = List(count) { int(input) }
                        if (parts.size >= 3) {
                            found = found.copy(gameVersion = "${parts[0]}.${parts[1]}.${parts[2]}")
                        }
                    } else {
                        repeat(count) { payload(input, itemType, 1) }
                    }
                }
                else -> payload(input, type, 1)
            }
        }
    }

    private fun payload(input: DataInputStream, type: Int, depth: Int) {
        if (depth > MAX_DEPTH) throw IOException("level.dat is nested too deeply")
        when (type) {
            1 -> skip(input, 1)
            2 -> skip(input, 2)
            3, 5 -> skip(input, 4)
            4, 6 -> skip(input, 8)
            7 -> skip(input, count(input))
            8 -> string(input)
            9 -> {
                val itemType = input.readUnsignedByte()
                repeat(count(input)) { payload(input, itemType, depth + 1) }
            }
            10 -> while (true) {
                val child = input.readUnsignedByte()
                if (child == 0) return
                string(input)
                payload(input, child, depth + 1)
            }
            11 -> skip(input, count(input) * 4)
            12 -> skip(input, count(input) * 8)
            else -> throw IOException("Unknown NBT tag $type")
        }
    }

    private fun modeName(value: Int): String? = when (value) {
        0 -> "Survival"
        1 -> "Creative"
        2 -> "Adventure"
        6 -> "Spectator"
        else -> null
    }

    private fun count(input: DataInputStream): Int {
        val value = int(input)
        if (value < 0 || value > MAX_LIST) throw IOException("Invalid length in level.dat")
        return value
    }

    private fun skip(input: DataInputStream, bytes: Int) = input.readFully(ByteArray(bytes))

    private fun string(input: DataInputStream): String {
        val low = input.readUnsignedByte()
        val bytes = ByteArray(low or (input.readUnsignedByte() shl 8))
        input.readFully(bytes)
        return String(bytes, Charsets.UTF_8)
    }

    private fun int(input: DataInputStream): Int = Integer.reverseBytes(input.readInt())

    private fun long(input: DataInputStream): Long = java.lang.Long.reverseBytes(input.readLong())
}
