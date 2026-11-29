package com.ekranix.tv

data class Channel(
    val name: String,
    val url: String,
    val logo: String,
    val group: String,
    val userAgent: String? = null,
    val referrer: String? = null,
)

/** Oynatıcının kanal değiştirirken kullandığı, o an ekranda listelenen kanallar. */
object ChannelStore {
    var channels: List<Channel> = emptyList()
    var index: Int = 0

    val current: Channel? get() = channels.getOrNull(index)

    fun move(delta: Int) {
        if (channels.isNotEmpty()) index = (index + delta).mod(channels.size)
    }
}
