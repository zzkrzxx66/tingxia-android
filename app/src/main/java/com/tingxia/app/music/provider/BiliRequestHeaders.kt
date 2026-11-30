package com.tingxia.app.music.provider

/** Some Bilibili mirrors reject mobile agents and initial requests without a byte range. */
internal object BiliRequestHeaders {
    const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36"
    val audio: Map<String, String> = mapOf(
        "Referer" to "https://www.bilibili.com/",
        "User-Agent" to USER_AGENT,
        // Media3 generates and overrides this header for nonzero positions or bounded reads.
        "Range" to "bytes=0-",
    )
}
