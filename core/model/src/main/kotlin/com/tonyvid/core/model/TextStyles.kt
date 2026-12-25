package com.tonyvid.core.model

/** Ready-made title looks. Applying one keeps the item's words, timing and place. */
enum class TextPreset(val label: String) {
    HEADLINE("Headline"),
    SUBTITLE("Subtitle"),
    LOWER_THIRD("Lower third"),
    CAPTION_BOX("Caption box"),
    OUTLINE_POP("Outline pop"),
    QUIET_SERIF("Quiet serif"),
    TYPEWRITER("Typewriter"),
    TAPE_LABEL("Tape label"),
    BIG_NUMBER("Big number"),
    CORNER_TAG("Corner tag");

    fun applyTo(t: TextItem): TextItem = when (this) {
        HEADLINE -> t.copy(font = TextFont.SANS_BOLD, size = 0.1f, colorArgb = 0xFFFFFFFF, background = TextBackground.SHADOW, accentArgb = 0xFF000000, align = TextAlign.CENTER, animationIn = TextAnimation.POP, animationOut = TextAnimation.FADE, fontPath = null)
        SUBTITLE -> t.copy(font = TextFont.SANS, size = 0.05f, colorArgb = 0xFFFFFFFF, background = TextBackground.SHADOW, accentArgb = 0xFF000000, align = TextAlign.CENTER, y = 0.86f, animationIn = TextAnimation.FADE, animationOut = TextAnimation.FADE, fontPath = null)
        LOWER_THIRD -> t.copy(font = TextFont.SANS_BOLD, size = 0.055f, colorArgb = 0xFF16130F, background = TextBackground.BOX, accentArgb = 0xFFF3EDE0, align = TextAlign.LEFT, x = 0.3f, y = 0.8f, animationIn = TextAnimation.SLIDE, animationOut = TextAnimation.FADE, fontPath = null)
        CAPTION_BOX -> t.copy(font = TextFont.SANS_BOLD, size = 0.052f, colorArgb = 0xFFFFFFFF, background = TextBackground.BOX, accentArgb = 0xB0000000, align = TextAlign.CENTER, y = 0.86f, animationIn = TextAnimation.NONE, animationOut = TextAnimation.NONE, fontPath = null)
        OUTLINE_POP -> t.copy(font = TextFont.CONDENSED, size = 0.11f, colorArgb = 0xFFF5C542, background = TextBackground.OUTLINE, accentArgb = 0xFF000000, align = TextAlign.CENTER, animationIn = TextAnimation.POP, animationOut = TextAnimation.POP, fontPath = null)
        QUIET_SERIF -> t.copy(font = TextFont.SERIF, size = 0.075f, colorArgb = 0xFFF3EDE0, background = TextBackground.NONE, align = TextAlign.CENTER, animationIn = TextAnimation.FADE, animationOut = TextAnimation.FADE, fontPath = null)
        TYPEWRITER -> t.copy(font = TextFont.MONO, size = 0.05f, colorArgb = 0xFFFFFFFF, background = TextBackground.SHADOW, accentArgb = 0xFF000000, align = TextAlign.LEFT, animationIn = TextAnimation.TYPEWRITER, animationOut = TextAnimation.FADE, fontPath = null)
        TAPE_LABEL -> t.copy(font = TextFont.MONO, size = 0.045f, colorArgb = 0xFF000000, background = TextBackground.BOX, accentArgb = 0xFFF5C542, align = TextAlign.LEFT, x = 0.25f, y = 0.15f, animationIn = TextAnimation.SLIDE, animationOut = TextAnimation.FADE, fontPath = null)
        BIG_NUMBER -> t.copy(font = TextFont.CONDENSED, size = 0.2f, colorArgb = 0xFFFFFFFF, background = TextBackground.SHADOW, accentArgb = 0xFF000000, align = TextAlign.CENTER, animationIn = TextAnimation.POP, animationOut = TextAnimation.FADE, fontPath = null)
        CORNER_TAG -> t.copy(font = TextFont.SANS_BOLD, size = 0.04f, colorArgb = 0xFFFFFFFF, background = TextBackground.BOX, accentArgb = 0xFFE53935, align = TextAlign.LEFT, x = 0.18f, y = 0.1f, animationIn = TextAnimation.FADE, animationOut = TextAnimation.FADE, fontPath = null)
    }
}

/** One-tap export settings for common destinations. */
enum class ExportPreset(val label: String, val settings: ExportSettings, val aspect: AspectRatio?) {
    VERTICAL("TikTok, Reels, Shorts", ExportSettings(Resolution.P1080, 30, VideoCodec.HEVC, Quality.HIGH), AspectRatio.PORTRAIT_9_16),
    YOUTUBE_4K("YouTube 4K", ExportSettings(Resolution.P2160, 30, VideoCodec.HEVC, Quality.MAXIMUM), AspectRatio.LANDSCAPE_16_9),
    YOUTUBE_HD("YouTube 1080p", ExportSettings(Resolution.P1080, 30, VideoCodec.H264, Quality.HIGH), AspectRatio.LANDSCAPE_16_9),
    FEED("Instagram feed", ExportSettings(Resolution.P1080, 30, VideoCodec.H264, Quality.HIGH), AspectRatio.PORTRAIT_4_5),
    WHATSAPP("WhatsApp, small file", ExportSettings(Resolution.P720, 30, VideoCodec.H264, Quality.STANDARD), null),
}
