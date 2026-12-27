package ir.mariaplayer.feeds

import ir.mariaplayer.i18n.AppStrings

enum class PodcastCategory(val id: String) {
    FEATURED("featured"),
    TECH("tech"),
    STORY_HISTORY("story"),
    SCIENCE_MIND("science"),
    BUSINESS("business"),
    MUSIC_ARTS("music"),
    NEWS_CULTURE("news"),
    TELEGRAM_GITHUB("telegram_github");

    fun label(s: AppStrings): String = when (this) {
        FEATURED -> s.feeds.catFeatured
        TECH -> s.feeds.catTech
        STORY_HISTORY -> s.feeds.catStoryHistory
        SCIENCE_MIND -> s.feeds.catScienceMind
        BUSINESS -> s.feeds.catBusiness
        MUSIC_ARTS -> s.feeds.catMusicArts
        NEWS_CULTURE -> s.feeds.catNewsCulture
        TELEGRAM_GITHUB -> s.feeds.catTelegramGithub
    }
}

enum class CatalogLanguage(val code: String) {
    ALL("all"),
    FA("fa"),
    EN("en"),
    AR("ar"),
    TR("tr"),
    MULTI("multi");

    fun label(s: AppStrings): String = when (this) {
        ALL -> s.feeds.langAll
        FA -> s.feeds.langPersian
        EN -> s.feeds.langEnglish
        AR -> s.feeds.langArabic
        TR -> s.feeds.langTurkish
        MULTI -> s.feeds.langOther
    }
}

data class PodcastDirectoryEntry(
    val id: String,
    val title: String,
    val emoji: String,
    val author: String,
    val description: String,
    val category: PodcastCategory,
    val language: CatalogLanguage,
    val sourceType: FeedSourceType,
    val urls: List<String>,
    val artworkUrl: String? = null,
    val searchSourceBadge: String = "Catalog",
    val directAudioUrl: String? = null,
    val durationMs: Long = 0L,
    val mimeType: String = "",
)

object PodcastDirectory {

    val curated: List<PodcastDirectoryEntry> = listOf(
        // ── Featured & Built-in Default Sources ──────────────────────────────
        PodcastDirectoryEntry(
            id = "cat_radiogeek",
            title = "رادیو جادی (RadioGeek)",
            emoji = "🐧",
            author = "جادی میرمیرانی",
            description = "پادکست دوست‌داشتنی گیک‌ها: تکنولوژی، لینوکس، جامعه، فلسفه آزاد و خبرهای فنی",
            category = PodcastCategory.TECH,
            language = CatalogLanguage.FA,
            sourceType = FeedSourceType.PODCAST_RSS,
            urls = listOf("https://anchor.fm/s/6048890/podcast/rss"),
        ),
        PodcastDirectoryEntry(
            id = "cat_mymp3",
            title = "موزیک ایرانی (MyMP3)",
            emoji = "🎧",
            author = "mymp3.ir",
            description = "تازه‌ترین آهنگ‌های پاپ و فارسی با کاور و پخش مستقیم از mymp3.ir",
            category = PodcastCategory.MUSIC_ARTS,
            language = CatalogLanguage.FA,
            sourceType = FeedSourceType.WEB_AUDIO,
            urls = listOf("https://mymp3.ir/"),
            searchSourceBadge = "Web",
        ),
        PodcastDirectoryEntry(
            id = "cat_mablue_podcast",
            title = "Mablue Podcasts",
            emoji = "🎙️",
            author = "mablue · GitHub",
            description = "مجموعه پادکست‌های گیت‌هاب Mablue",
            category = PodcastCategory.TELEGRAM_GITHUB,
            language = CatalogLanguage.FA,
            sourceType = FeedSourceType.GITHUB_MEDIA,
            urls = listOf("https://github.com/mablue/mablue.github.io/tree/main/media/podcast"),
            searchSourceBadge = "GitHub",
        ),
        PodcastDirectoryEntry(
            id = "cat_mablue_music",
            title = "Mablue Music",
            emoji = "🎼",
            author = "mablue · GitHub",
            description = "مجموعه موسیقی و فایل‌های صوتی گیت‌هاب Mablue",
            category = PodcastCategory.MUSIC_ARTS,
            language = CatalogLanguage.FA,
            sourceType = FeedSourceType.GITHUB_MEDIA,
            urls = listOf("https://github.com/mablue/mablue.github.io/tree/main/media/music"),
            searchSourceBadge = "GitHub",
        ),

        // ── Persian Tech & Software ──────────────────────────────────────────
        PodcastDirectoryEntry(
            id = "cat_tabaghe16",
            title = "طبقه ۱۶ (Tabaghe 16)",
            emoji = "🏢",
            author = "سهیل علوی",
            description = "گفتگوهای فنی و استارتاپی با مهندسان نرم‌افزار، کارآفرینان و معماران سیستم",
            category = PodcastCategory.TECH,
            language = CatalogLanguage.FA,
            sourceType = FeedSourceType.PODCAST_RSS,
            urls = listOf("https://feeds.acast.com/public/shows/625bd31dc030a00012e0dba7"),
        ),
        PodcastDirectoryEntry(
            id = "cat_rokh_tg",
            title = "پادکست رخ (تلگرام)",
            emoji = "🏛️",
            author = "امیر سودبخش · @rokhpodcast",
            description = "کانال رسمی تلگرام پادکست رخ با لینک مستقیم MP3 اپیزودهای تاریخ و سرگذشت",
            category = PodcastCategory.TELEGRAM_GITHUB,
            language = CatalogLanguage.FA,
            sourceType = FeedSourceType.TELEGRAM_CHANNEL,
            urls = listOf("https://t.me/s/rokhpodcast"),
            searchSourceBadge = "Telegram",
        ),
        PodcastDirectoryEntry(
            id = "cat_radiojavan_tg",
            title = "رادیو جوان (تلگرام)",
            emoji = "📻",
            author = "Radio Javan · @radiojavan",
            description = "جدیدترین قطعات موسیقی ایرانی در کانال عمومی تلگرام رادیو جوان",
            category = PodcastCategory.TELEGRAM_GITHUB,
            language = CatalogLanguage.FA,
            sourceType = FeedSourceType.TELEGRAM_CHANNEL,
            urls = listOf("https://t.me/s/radiojavan"),
            searchSourceBadge = "Telegram",
        ),
        PodcastDirectoryEntry(
            id = "cat_sc_persian_jazz",
            title = "Persian Jazz (SoundCloud)",
            emoji = "🎷",
            author = "SoundCloud Playlist",
            description = "مجموعه قطعات جاز، تلفیقی و بی‌کلام ایرانی در ساندکلود",
            category = PodcastCategory.MUSIC_ARTS,
            language = CatalogLanguage.FA,
            sourceType = FeedSourceType.SOUNDCLOUD,
            urls = listOf("https://soundcloud.com/step-one-muscat/sets/persian-jazz"),
            searchSourceBadge = "SoundCloud",
        ),
        PodcastDirectoryEntry(
            id = "cat_ravaq_fa",
            title = "کانال تلگرام جادی (Jadi)",
            emoji = "📡",
            author = "جادی · Telegram",
            description = "کانال رسمی جادی و رادیوگیک در تلگرام",
            category = PodcastCategory.TELEGRAM_GITHUB,
            language = CatalogLanguage.FA,
            sourceType = FeedSourceType.TELEGRAM_CHANNEL,
            urls = listOf("https://t.me/s/jadinet"),
            searchSourceBadge = "Telegram",
        ),
        PodcastDirectoryEntry(
            id = "cat_radiodaal",
            title = "رادیو دال (Radio Daal)",
            emoji = "💻",
            author = "آرش طاهر",
            description = "گفتگو درباره برنامه‌نویسی، مهندسی نرم‌افزار، مهاجرت و زندگی در دنیای فناوری",
            category = PodcastCategory.TECH,
            language = CatalogLanguage.FA,
            sourceType = FeedSourceType.PODCAST_RSS,
            urls = listOf("https://radiodaal.arashTaher.com/podcast.rss"),
        ),

        // ── Persian Story, History & Society ─────────────────────────────────
        PodcastDirectoryEntry(
            id = "cat_channelb",
            title = "چنل‌بی (Channel B)",
            emoji = "📻",
            author = "علی بندری",
            description = "روایت داستان‌های واقعی جذاب از گزارش‌های مطبوعات معتبر دنیا",
            category = PodcastCategory.STORY_HISTORY,
            language = CatalogLanguage.FA,
            sourceType = FeedSourceType.PODCAST_RSS,
            urls = listOf("https://feeds.acast.com/public/shows/651e9d60130f3400115df9a0"),
        ),
        PodcastDirectoryEntry(
            id = "cat_bplus",
            title = "بی‌پلاس (Bplus)",
            emoji = "📘",
            author = "علی بندری",
            description = "خلاصه کتاب‌های غیرداستانی برتر دنیا به زبان ساده و شنیدنی",
            category = PodcastCategory.SCIENCE_MIND,
            language = CatalogLanguage.FA,
            sourceType = FeedSourceType.PODCAST_RSS,
            urls = listOf("https://feeds.acast.com/public/shows/65417dfc6143f1001280fb90"),
        ),
        PodcastDirectoryEntry(
            id = "cat_rokh",
            title = "پادکست رخ (Rokh)",
            emoji = "🏛️",
            author = "امیر سودبخش",
            description = "روایت تاریخ و سرگذشت شخصیت‌ها و رویدادهای بزرگ معاصر و جهان",
            category = PodcastCategory.STORY_HISTORY,
            language = CatalogLanguage.FA,
            sourceType = FeedSourceType.PODCAST_RSS,
            urls = listOf("https://feeds.acast.com/public/shows/65e095ffbec0f30016047f7e"),
        ),
        PodcastDirectoryEntry(
            id = "cat_radiomarz",
            title = "رادیو مرز (Radio Marz)",
            emoji = "🧭",
            author = "پادکست رادیو مرز",
            description = "شنیدن روایت آدم‌ها و زیسته‌های متفاوت در حاشیه و متن جامعه",
            category = PodcastCategory.NEWS_CULTURE,
            language = CatalogLanguage.FA,
            sourceType = FeedSourceType.PODCAST_RSS,
            urls = listOf("https://feeds.acast.com/public/shows/65674fccc3ca8a00127b7474"),
        ),
        PodcastDirectoryEntry(
            id = "cat_digest",
            title = "دایجست (Digesttt)",
            emoji = "🧩",
            author = "دایجست",
            description = "توضیح پدیده‌ها، اقتصاد، تاریخ و موضوعات روز دنیا به زبان ساده",
            category = PodcastCategory.SCIENCE_MIND,
            language = CatalogLanguage.FA,
            sourceType = FeedSourceType.PODCAST_RSS,
            urls = listOf("https://feed.podbean.com/digesttt/feed.xml"),
        ),
        PodcastDirectoryEntry(
            id = "cat_sekke",
            title = "پادکست سکه (Sekke)",
            emoji = "🪙",
            author = "مهدی ناجی و تیم سکه",
            description = "تحلیل‌های عمیق اقتصادی، سیاست‌گذاری و کسب‌وکار",
            category = PodcastCategory.BUSINESS,
            language = CatalogLanguage.FA,
            sourceType = FeedSourceType.PODCAST_RSS,
            urls = listOf("https://rss.audiyacreators.one/cmhwf2in54yyt7d2lx04o"),
        ),
        PodcastDirectoryEntry(
            id = "cat_factnameh",
            title = "فکت‌نامه (Factnameh)",
            emoji = "🔍",
            author = "فکت‌نامه",
            description = "درستی‌سنجی خبرها، شایعات و ادعاهای عمومی",
            category = PodcastCategory.NEWS_CULTURE,
            language = CatalogLanguage.FA,
            sourceType = FeedSourceType.PODCAST_RSS,
            urls = listOf("https://feed.podbean.com/factnameh/feed.xml"),
        ),
        PodcastDirectoryEntry(
            id = "cat_masty_rasty",
            title = "مستی و راستی",
            emoji = "🎭",
            author = "Masty o Rasty",
            description = "گفتگوهای صمیمی فرهنگی، فیلم، کتاب و داستان‌های روزمره",
            category = PodcastCategory.NEWS_CULTURE,
            language = CatalogLanguage.FA,
            sourceType = FeedSourceType.PODCAST_RSS,
            urls = listOf("https://feeds.acast.com/public/shows/66ddea9a505674fba498fcff"),
        ),
        PodcastDirectoryEntry(
            id = "cat_ferdowsi",
            title = "فردوسی‌خوانی",
            emoji = "⚔️",
            author = "امیر خادم",
            description = "شاهنامه‌خوانی و روایت واکاوی داستان‌های حماسی شاهنامه فردوسی",
            category = PodcastCategory.STORY_HISTORY,
            language = CatalogLanguage.FA,
            sourceType = FeedSourceType.PODCAST_RSS,
            urls = listOf("https://feeds.acast.com/public/shows/6aac41b28de3b43b6a9c8227"),
        ),

        // ── English: Tech, Science, Story, Business, Music, News ─────────────
        PodcastDirectoryEntry(
            id = "cat_darknet_diaries",
            title = "Darknet Diaries",
            emoji = "🕵️",
            author = "Jack Rhysider",
            description = "True stories from the dark side of the Internet: hackers, cybercrime, pentesting.",
            category = PodcastCategory.TECH,
            language = CatalogLanguage.EN,
            sourceType = FeedSourceType.PODCAST_RSS,
            urls = listOf("https://feeds.megaphone.fm/darknetdiaries"),
        ),
        PodcastDirectoryEntry(
            id = "cat_syntax_fm",
            title = "Syntax - Web Development",
            emoji = "⚡",
            author = "Wes Bos & Scott Tolinski",
            description = "Tasty web development treats: JS, TypeScript, CSS, AI, and architecture.",
            category = PodcastCategory.TECH,
            language = CatalogLanguage.EN,
            sourceType = FeedSourceType.PODCAST_RSS,
            urls = listOf("https://feed.syntax.fm/rss"),
        ),
        PodcastDirectoryEntry(
            id = "cat_lex_fridman",
            title = "Lex Fridman Podcast",
            emoji = "🤖",
            author = "Lex Fridman",
            description = "Long-form conversations on AI, science, history, philosophy, and engineering.",
            category = PodcastCategory.TECH,
            language = CatalogLanguage.EN,
            sourceType = FeedSourceType.PODCAST_RSS,
            urls = listOf("https://lexfridman.com/feed/podcast/"),
        ),
        PodcastDirectoryEntry(
            id = "cat_se_daily",
            title = "Software Engineering Daily",
            emoji = "🛠️",
            author = "SE Daily",
            description = "Technical interviews about software architecture, distributed systems, and AI.",
            category = PodcastCategory.TECH,
            language = CatalogLanguage.EN,
            sourceType = FeedSourceType.PODCAST_RSS,
            urls = listOf("https://softwareengineeringdaily.com/feed/"),
        ),
        PodcastDirectoryEntry(
            id = "cat_vergecast",
            title = "The Vergecast",
            emoji = "📱",
            author = "The Verge",
            description = "Flagship weekly tech & gadgets roundtable.",
            category = PodcastCategory.TECH,
            language = CatalogLanguage.EN,
            sourceType = FeedSourceType.PODCAST_RSS,
            urls = listOf("https://feeds.megaphone.fm/vergecast"),
        ),
        PodcastDirectoryEntry(
            id = "cat_99pi",
            title = "99% Invisible",
            emoji = "📐",
            author = "Roman Mars",
            description = "Hidden design, architecture, and the unseen infrastructure shaping our world.",
            category = PodcastCategory.STORY_HISTORY,
            language = CatalogLanguage.EN,
            sourceType = FeedSourceType.PODCAST_RSS,
            urls = listOf("https://feeds.simplecast.com/BqbsxVfO"),
        ),
        PodcastDirectoryEntry(
            id = "cat_hardcore_history",
            title = "Dan Carlin's Hardcore History",
            emoji = "🏺",
            author = "Dan Carlin",
            description = "Epic, immersive deep-dives into world history's pivotal moments.",
            category = PodcastCategory.STORY_HISTORY,
            language = CatalogLanguage.EN,
            sourceType = FeedSourceType.PODCAST_RSS,
            urls = listOf("https://feeds.feedburner.com/dancarlin/history?format=xml"),
        ),
        PodcastDirectoryEntry(
            id = "cat_radiolab",
            title = "Radiolab",
            emoji = "🔬",
            author = "WNYC Studios",
            description = "Curiosity-driven audio journalism on science, philosophy, and human stories.",
            category = PodcastCategory.SCIENCE_MIND,
            language = CatalogLanguage.EN,
            sourceType = FeedSourceType.PODCAST_RSS,
            urls = listOf("https://feeds.simplecast.com/EmVW7VGp"),
        ),
        PodcastDirectoryEntry(
            id = "cat_huberman",
            title = "Huberman Lab",
            emoji = "🧠",
            author = "Dr. Andrew Huberman",
            description = "Neuroscience and actionable science-based tools for sleep, focus, and health.",
            category = PodcastCategory.SCIENCE_MIND,
            language = CatalogLanguage.EN,
            sourceType = FeedSourceType.PODCAST_RSS,
            urls = listOf("https://feeds.megaphone.fm/hubermanlab"),
        ),
        PodcastDirectoryEntry(
            id = "cat_ted_daily",
            title = "TED Talks Daily",
            emoji = "💡",
            author = "TED",
            description = "Thought-provoking ideas across AI, design, psychology, and global culture.",
            category = PodcastCategory.SCIENCE_MIND,
            language = CatalogLanguage.EN,
            sourceType = FeedSourceType.PODCAST_RSS,
            urls = listOf("https://feeds.acast.com/public/shows/67587e77c705e441797aff96"),
        ),
        PodcastDirectoryEntry(
            id = "cat_sysk",
            title = "Stuff You Should Know",
            emoji = "📚",
            author = "Josh & Chuck",
            description = "How everything works: history, oddities, everyday science, and culture.",
            category = PodcastCategory.SCIENCE_MIND,
            language = CatalogLanguage.EN,
            sourceType = FeedSourceType.PODCAST_RSS,
            urls = listOf("https://feeds.acast.com/public/shows/69a1cf6b1432e406034535bf"),
        ),
        PodcastDirectoryEntry(
            id = "cat_planet_money",
            title = "Planet Money",
            emoji = "💵",
            author = "NPR",
            description = "The economy explained through vivid stories and sharp journalism.",
            category = PodcastCategory.BUSINESS,
            language = CatalogLanguage.EN,
            sourceType = FeedSourceType.PODCAST_RSS,
            urls = listOf("https://feeds.npr.org/510289/podcast.xml"),
        ),
        PodcastDirectoryEntry(
            id = "cat_hibt",
            title = "How I Built This",
            emoji = "🚀",
            author = "Guy Raz",
            description = "Founders tell the real stories behind iconic companies and movements.",
            category = PodcastCategory.BUSINESS,
            language = CatalogLanguage.EN,
            sourceType = FeedSourceType.PODCAST_RSS,
            urls = listOf("https://rss.art19.com/how-i-built-this"),
        ),
        PodcastDirectoryEntry(
            id = "cat_song_exploder",
            title = "Song Exploder",
            emoji = "🎧",
            author = "Hrishikesh Hirway",
            description = "Musicians take apart their songs track by track and reveal how they wrote them.",
            category = PodcastCategory.MUSIC_ARTS,
            language = CatalogLanguage.EN,
            sourceType = FeedSourceType.PODCAST_RSS,
            urls = listOf("https://feed.songexploder.net/SongExploder"),
        ),
        PodcastDirectoryEntry(
            id = "cat_all_songs",
            title = "All Songs Considered",
            emoji = "🎶",
            author = "NPR Music",
            description = "New music discovery, interviews, and Tiny Desk stories.",
            category = PodcastCategory.MUSIC_ARTS,
            language = CatalogLanguage.EN,
            sourceType = FeedSourceType.PODCAST_RSS,
            urls = listOf("https://feeds.npr.org/510019/podcast.xml"),
        ),
        PodcastDirectoryEntry(
            id = "cat_bbc_global_news",
            title = "Global News Podcast",
            emoji = "🌐",
            author = "BBC World Service",
            description = "Twice-daily concise global news briefings from BBC correspondents worldwide.",
            category = PodcastCategory.NEWS_CULTURE,
            language = CatalogLanguage.EN,
            sourceType = FeedSourceType.PODCAST_RSS,
            urls = listOf("https://podcasts.files.bbci.co.uk/p02nq0gn.rss"),
        ),

        // ── Arabic / Turkish / International ─────────────────────────────────
        PodcastDirectoryEntry(
            id = "cat_thmanyah_fnjan",
            title = "فنجان مع عبدالرحمن أبومالح (Finjan)",
            emoji = "☕",
            author = "ثمانية · Thmanyah",
            description = "بودكاست حواري عربي شهير في الثقافة، الفكر، المجتمع، والتاريخ",
            category = PodcastCategory.NEWS_CULTURE,
            language = CatalogLanguage.AR,
            sourceType = FeedSourceType.PODCAST_RSS,
            urls = listOf("https://files.hosting.thmanyah.com/podcasts/89/1713955813943-768/rss-feed.rss"),
        ),
        PodcastDirectoryEntry(
            id = "cat_abajora",
            title = "بودكاست أباجورة (Abajora)",
            emoji = "🛋️",
            author = "لبنى الخميس",
            description = "قصص ملهمة وأفكار ثقافية وإنسانية عربية",
            category = PodcastCategory.STORY_HISTORY,
            language = CatalogLanguage.AR,
            sourceType = FeedSourceType.PODCAST_RSS,
            urls = listOf("https://feeds.soundcloud.com/users/soundcloud:users:263132506/sounds.rss"),
        ),
        PodcastDirectoryEntry(
            id = "cat_nasil_olunur",
            title = "Nasıl Olunur? (Nilay Örnek)",
            emoji = "🎙️",
            author = "Nilay Örnek",
            description = "Mesleklerin ve hayatların perde arkasını anlatan popüler Türkçe söyleşi serisi",
            category = PodcastCategory.NEWS_CULTURE,
            language = CatalogLanguage.TR,
            sourceType = FeedSourceType.PODCAST_RSS,
            urls = listOf("https://feeds.simplecast.com/TRRbx_5C"),
        ),
        PodcastDirectoryEntry(
            id = "cat_bbc_6min_english",
            title = "6 Minute English",
            emoji = "🇬🇧",
            author = "BBC Learning English",
            description = "Short, clear everyday English episodes great for daily listening practice",
            category = PodcastCategory.SCIENCE_MIND,
            language = CatalogLanguage.MULTI,
            sourceType = FeedSourceType.PODCAST_RSS,
            urls = listOf("https://podcasts.files.bbci.co.uk/p02pc9tn.rss"),
        ),
    )

    /**
     * Searches multiple independent sources concurrently via [UnifiedSearchCoordinator].
     */
    suspend fun searchMultiSource(
        query: String,
        languageFilter: CatalogLanguage = CatalogLanguage.ALL,
    ): List<PodcastDirectoryEntry> =
        UnifiedSearchCoordinator.searchRemoteSources(query, languageFilter, runNetworkProviders = true)

    fun guessLanguageFromText(text: String): CatalogLanguage {
        var hasPersianChar = false
        var hasArabic = false
        for (ch in text) {
            val c = ch.code
            if (c in 0x067E..0x06CC && c in setOf(0x067E, 0x0686, 0x0698, 0x06AF, 0x06A9, 0x06CC)) {
                hasPersianChar = true
                break
            }
            if (c in 0x0600..0x06FF) hasArabic = true
        }
        return when {
            hasPersianChar -> CatalogLanguage.FA
            hasArabic -> CatalogLanguage.AR
            else -> CatalogLanguage.EN
        }
    }

    fun guessCategory(title: String, desc: String): PodcastCategory {
        val low = "$title $desc".lowercase()
        return when {
            "tech" in low || "software" in low || "code" in low || "linux" in low || "تک" in low || "برنامه" in low ->
                PodcastCategory.TECH
            "history" in low || "story" in low || "تاریخ" in low || "داستان" in low ->
                PodcastCategory.STORY_HISTORY
            "science" in low || "psychology" in low || "علم" in low || "روان" in low ->
                PodcastCategory.SCIENCE_MIND
            "business" in low || "econom" in low || "اقتصاد" in low || "کسب" in low ->
                PodcastCategory.BUSINESS
            "music" in low || "art" in low || "موسیقی" in low ->
                PodcastCategory.MUSIC_ARTS
            else -> PodcastCategory.NEWS_CULTURE
        }
    }
}
