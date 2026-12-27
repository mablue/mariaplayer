package ir.mariaplayer.i18n

import ir.mariaplayer.feeds.FeedSourceType

data class FeedStrings(
    val catFeatured: String = "All",
    val catTech: String = "Tech & Linux",
    val catStoryHistory: String = "Story & History",
    val catScienceMind: String = "Science & Mind",
    val catBusiness: String = "Business",
    val catMusicArts: String = "Music & Arts",
    val catNewsCulture: String = "News & Culture",
    val catTelegramGithub: String = "Telegram & GitHub",
    val langAll: String = "All",
    val langPersian: String = "فارسی",
    val langEnglish: String = "English",
    val langArabic: String = "العربية",
    val langTurkish: String = "Türkçe",
    val langOther: String = "Other",

    val discoverPodcastsMenu: String = "Podcasts & Feeds Hub",
    val addFeedMenu: String = "Add RSS / Telegram / GitHub",
    val chooseNewTabTypeTitle: String = "Create New Playlist Tab",
    val createSmartOrManualChoice: String = "Smart / Manual Playlist",
    val createSmartOrManualDesc: String = "Filter local audio by duration, bitrate, folder or rules",
    val discoverPodcastsChoice: String = "Podcast Directory & Search",
    val discoverPodcastsDesc: String = "Browse multilingual podcasts or search across online sources",
    val addFeedOrPodcastChoice: String = "Custom RSS, Telegram or GitHub",
    val addFeedOrPodcastDesc: String = "Subscribe to RSS XML, @channel / t.me, GitHub folder, or M3U",

    val finderTitle: String = "Podcast & Audio Finder",
    val finderSearchHint: String = "Search songs, podcasts, SoundCloud, radio or paste URL/@channel...",
    val finderSearching: String = "Searching SoundCloud, MyMP3, Podcasts, Archive, Radio...",
    val finderNoResults: String = "No podcasts matched. Try another term or paste a direct RSS / SoundCloud / t.me / GitHub URL.",
    val subscribeBtn: String = "Add Tab",
    val subscribedBtn: String = "Added",
    val openTabBtn: String = "Open",
    val quickPlayBtn: String = "Play",
    val editCustomBtn: String = "Edit",
    val refreshAllFeedsBtn: String = "Refresh All",
    val syncPolicyLabel: String = "Auto-check:",
    val syncIntervalManual: String = "Manual only",
    val syncIntervalHours: (Int) -> String = { h -> "Every ${h}h" },
    val syncIntervalWeekly: String = "Weekly",
    val inheritGlobalSync: (String) -> String = { global -> "Default ($global)" },

    val editorCreateTitle: String = "New Feed Playlist",
    val editorEditTitle: String = "Edit Feed Playlist",
    val tabLabelInput: String = "Tab Emoji & Name",
    val sourceTypeHeading: String = "Source Type",
    val sourceRss: String = "Podcast RSS / Atom",
    val sourceTelegram: String = "Telegram Channel / Group",
    val sourceGitHub: String = "GitHub Media Folder",
    val sourceSoundCloud: String = "SoundCloud",
    val sourceWeb: String = "Web Audio / M3U / Archive",
    val urlsLabel: String = "Feed URL(s) or @channel (one per line)",
    val urlsHint: String = "https://soundcloud.com/artist\nor @rokhpodcast\nor RSS / github.com/.../tree/main/media",
    val syncOverrideHeading: String = "Background Check Interval (No Retry Spam)",
    val syncPolicyNote: String = "Checks once per interval only when opened or initialized. Failed/offline attempts wait cleanly until next interval.",
    val testConnectionBtn: String = "Test & Preview",
    val testingConnection: String = "Checking feed...",
    val testSuccessCount: (Int) -> String = { n -> "Found $n playable audio items" },
    val testFailedMsg: (String) -> String = { err -> "Check failed: $err" },
    val previewEpisodesLabel: String = "Preview Episodes",

    val feedBadgeRss: String = "RSS Podcast",
    val feedBadgeTelegram: String = "Telegram",
    val feedBadgeGitHub: String = "GitHub",
    val feedBadgeSoundCloud: String = "SoundCloud",
    val feedBadgeWeb: String = "Web / M3U",
    val refreshNowBtn: String = "Refresh",
    val refreshingLabel: String = "Checking...",
    val lastSyncNever: String = "Not synced yet",
    val lastSyncJustNow: String = "Synced just now",
    val lastSyncMinutes: (Int) -> String = { m -> "Synced ${m}m ago" },
    val lastSyncHours: (Int) -> String = { h -> "Synced ${h}h ago" },
    val lastSyncDays: (Int) -> String = { d -> "Synced ${d}d ago" },
    val feedEmptyMessage: String = "No cached episodes yet.\nTap Refresh when online to fetch episodes.",
    val feedSyncErrorNote: (String) -> String = { err -> "Last check: $err" },
    val playbackOfflineError: String = "No internet connection — cannot stream online audio",
    val playbackNetworkPaused: String = "Network connection failed — playback paused",

    // Unified Home Search
    val searchScopeAll: String = "All",
    val searchScopeLocal: String = "My Library",
    val searchScopePodcasts: String = "Podcasts",
    val searchScopeMusicRadio: String = "Music & Radio",
    val unifiedSearchHint: String = "Search songs, podcasts, SoundCloud, radio or paste link...",
    val unifiedSearchLocalHeader: String = "On Device & My Tabs",
    val unifiedSearchOnlineHeader: String = "Online Sources & Catalog",
    val unifiedSearchSearchingRemote: String = "Searching podcasts, SoundCloud, MyMP3, Archive, Radio...",
    val unifiedSearchOfflineHint: String = "Offline — showing matching device library & cached tabs only",
    val unifiedSearchNoMatches: String = "No local or online results matched.",

    // Unified Playlist Builder
    val builderSheetTitle: String = "Create Playlist / Source",
    val builderTabLocalSmart: String = "Smart / Local",
    val builderTabOnlineLink: String = "Online Link",
    val builderTabCatalog: String = "Catalog & Search",
    val unifiedHubMenu: String = "Create Playlist & Discover Sources",
) {
    fun scopeLabel(scope: ir.mariaplayer.feeds.UnifiedSearchScope): String = when (scope) {
        ir.mariaplayer.feeds.UnifiedSearchScope.ALL -> searchScopeAll
        ir.mariaplayer.feeds.UnifiedSearchScope.LOCAL -> searchScopeLocal
        ir.mariaplayer.feeds.UnifiedSearchScope.PODCASTS -> searchScopePodcasts
        ir.mariaplayer.feeds.UnifiedSearchScope.MUSIC_RADIO -> searchScopeMusicRadio
    }

    fun sourceBadge(type: FeedSourceType): String = when (type) {
        FeedSourceType.PODCAST_RSS -> feedBadgeRss
        FeedSourceType.TELEGRAM_CHANNEL -> feedBadgeTelegram
        FeedSourceType.GITHUB_MEDIA -> feedBadgeGitHub
        FeedSourceType.SOUNDCLOUD -> feedBadgeSoundCloud
        FeedSourceType.WEB_AUDIO -> feedBadgeWeb
    }

    fun sourceShortLabel(type: FeedSourceType): String = when (type) {
        FeedSourceType.PODCAST_RSS -> sourceRss
        FeedSourceType.TELEGRAM_CHANNEL -> sourceTelegram
        FeedSourceType.GITHUB_MEDIA -> sourceGitHub
        FeedSourceType.SOUNDCLOUD -> sourceSoundCloud
        FeedSourceType.WEB_AUDIO -> sourceWeb
    }

    fun intervalLabel(hours: Int): String = when {
        hours < 0 -> syncIntervalManual
        hours >= 168 -> syncIntervalWeekly
        else -> syncIntervalHours(hours)
    }

    fun formatSyncAge(lastSuccessMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        if (lastSuccessMs <= 0L) return lastSyncNever
        val diffMs = (nowMs - lastSuccessMs).coerceAtLeast(0L)
        val mins = (diffMs / 60_000L).toInt()
        val hours = (diffMs / 3_600_000L).toInt()
        val days = hours / 24
        return when {
            mins < 2 -> lastSyncJustNow
            hours < 1 -> lastSyncMinutes(mins)
            hours < 24 -> lastSyncHours(hours)
            else -> lastSyncDays(days)
        }
    }
}

val EnglishFeedStrings = FeedStrings()

val PersianFeedStrings = FeedStrings(
    catFeatured = "همه",
    catTech = "فناوری و نرم‌افزار",
    catStoryHistory = "داستان و تاریخ",
    catScienceMind = "علم، کتاب و ذهن",
    catBusiness = "اقتصاد و کسب‌وکار",
    catMusicArts = "موسیقی و هنر",
    catNewsCulture = "خبر و فرهنگ",
    catTelegramGithub = "تلگرام و گیت‌هاب",
    langAll = "همه زبان‌ها",
    langPersian = "فارسی",
    langEnglish = "انگلیسی",
    langArabic = "عربی",
    langTurkish = "ترکی",
    langOther = "سایر",

    discoverPodcastsMenu = "کشف پادکست و فیدها",
    addFeedMenu = "افزودن RSS / تلگرام / گیت‌هاب",
    chooseNewTabTypeTitle = "ساخت تب / پلی‌لیست جدید",
    createSmartOrManualChoice = "پلی‌لیست هوشمند / دستی",
    createSmartOrManualDesc = "فیلتر فایل‌های گوشی بر اساس مدت زمان، پوشه، کیفیت یا دستی",
    discoverPodcastsChoice = "دایرکتوری و جستجوی پادکست",
    discoverPodcastsDesc = "مرور پادکست‌های دسته‌بندی‌شده (فارسی و جهانی) + جستجوی چندمنبعی",
    addFeedOrPodcastChoice = "لینک RSS، کانال تلگرام یا پوشه گیت‌هاب",
    addFeedOrPodcastDesc = "افزودن مستقیم فید پادکست، @channel / t.me، گیت‌هاب یا M3U",

    finderTitle = "یابنده موزیک، پادکست و رادیو",
    finderSearchHint = "جستجو در ساندکلود، MyMP3، پادکست، رادیو یا چسباندن لینک...",
    finderSearching = "در حال جستجو در SoundCloud، MyMP3، پادکست‌ها، Archive و رادیو...",
    finderNoResults = "موردی پیدا نشد. عبارت دیگری بزنید یا لینک مستقیم RSS / SoundCloud / تلگرام / گیت‌هاب را وارد کنید.",
    subscribeBtn = "افزودن تب",
    subscribedBtn = "اضافه شد",
    openTabBtn = "باز کردن",
    quickPlayBtn = "پخش",
    editCustomBtn = "ویرایش",
    refreshAllFeedsBtn = "بروزرسانی همه",
    syncPolicyLabel = "چک خودکار:",
    syncIntervalManual = "فقط دستی",
    syncIntervalHours = { h -> "هر ${h} ساعت" },
    syncIntervalWeekly = "هفتگی",
    inheritGlobalSync = { global -> "پیش‌فرض ($global)" },

    editorCreateTitle = "ساخت پلی‌لیست فید جدید",
    editorEditTitle = "ویرایش پلی‌لیست فید",
    tabLabelInput = "ایموجی و نام تب",
    sourceTypeHeading = "نوع منبع",
    sourceRss = "فید پادکست (RSS / Atom)",
    sourceTelegram = "کانال / گروه تلگرام",
    sourceGitHub = "پوشه صوتی گیت‌هاب",
    sourceSoundCloud = "ساندکلود (SoundCloud)",
    sourceWeb = "لینک صوتی وب / M3U / آرشیو",
    urlsLabel = "آدرس(ها) یا آیدی تلگرام (هر خط یک مورد)",
    urlsHint = "https://soundcloud.com/artist\nیا @rokhpodcast\nیا لینک RSS / github.com/.../tree/main/media",
    syncOverrideHeading = "بازه چک خودکار (بدون تلاش مکرر آزاردهنده)",
    syncPolicyNote = "در هر بازه فقط یک بار چک می‌شود؛ در صورت قطعی اینترنت تا سررسید بعدی ریترای نمی‌زند مگر اینکه دستی Refresh بزنید.",
    testConnectionBtn = "تست و پیش‌نمایش",
    testingConnection = "در حال بررسی منبع...",
    testSuccessCount = { n -> "$n فایل صوتی قابل پخش پیدا شد" },
    testFailedMsg = { err -> "خطا در بررسی: $err" },
    previewEpisodesLabel = "پیش‌نمایش قسمت‌ها",

    feedBadgeRss = "پادکست RSS",
    feedBadgeTelegram = "تلگرام",
    feedBadgeGitHub = "گیت‌هاب",
    feedBadgeSoundCloud = "SoundCloud",
    feedBadgeWeb = "وب / M3U",
    refreshNowBtn = "بروزرسانی",
    refreshingLabel = "در حال بررسی...",
    lastSyncNever = "هنوز دریافت نشده",
    lastSyncJustNow = "هم‌اکنون بروز شد",
    lastSyncMinutes = { m -> "$m دقیقه پیش" },
    lastSyncHours = { h -> "$h ساعت پیش" },
    lastSyncDays = { d -> "$d روز پیش" },
    feedEmptyMessage = "هنوز قسمتی ذخیره نشده است.\nهنگام اتصال به اینترنت دکمه بروزرسانی را بزنید.",
    feedSyncErrorNote = { err -> "آخرین بررسی: $err" },
    playbackOfflineError = "اتصال اینترنت برقرار نیست — پخش آنلاین امکان‌پذیر نیست",
    playbackNetworkPaused = "خطا در اتصال شبکه — پخش متوقف شد",

    searchScopeAll = "همه",
    searchScopeLocal = "کتابخانه من",
    searchScopePodcasts = "پادکست‌ها",
    searchScopeMusicRadio = "موزیک و رادیو",
    unifiedSearchHint = "جستجو در گوشی، پادکست، ساندکلود، رادیو یا چسباندن لینک...",
    unifiedSearchLocalHeader = "در گوشی و تب‌های شما",
    unifiedSearchOnlineHeader = "منابع آنلاین و دایرکتوری",
    unifiedSearchSearchingRemote = "در حال جستجو در پادکست‌ها، SoundCloud، MyMP3، آرشیو و رادیو...",
    unifiedSearchOfflineHint = "آفلاین — فقط نتایج کتابخانه گوشی و تب‌های ذخیره‌شده نمایش داده می‌شوند",
    unifiedSearchNoMatches = "نتیجه محلی یا آنلاینی با این عبارت پیدا نشد.",

    builderSheetTitle = "ساخت پلی‌لیست / منبع جدید",
    builderTabLocalSmart = "هوشمند / محلی",
    builderTabOnlineLink = "لینک آنلاین",
    builderTabCatalog = "کشف و دایرکتوری",
    unifiedHubMenu = "ساخت پلی‌لیست و کشف منابع",
)

val TurkishFeedStrings = FeedStrings(
    catFeatured = "Tümü",
    catTech = "Teknoloji",
    catStoryHistory = "Hikaye & Tarih",
    catScienceMind = "Bilim & Kitap",
    catBusiness = "Ekonomi",
    catMusicArts = "Müzik & Sanat",
    catNewsCulture = "Haber & Kültür",
    catTelegramGithub = "Telegram & GitHub",
    langAll = "Tüm diller",
    discoverPodcastsMenu = "Podcast & Akış Keşfet",
    addFeedMenu = "RSS / Telegram / GitHub Ekle",
    finderTitle = "Podcast & Akış Bulucu",
    subscribeBtn = "Ekle",
    subscribedBtn = "Eklendi",
    openTabBtn = "Aç",
    refreshNowBtn = "Yenile",
    refreshingLabel = "Kontrol ediliyor...",
    syncIntervalManual = "Sadece manuel",
    syncIntervalHours = { h -> "${h} sa" },
    syncIntervalWeekly = "Haftalık",
    playbackOfflineError = "İnternet bağlantısı yok — çevrimiçi ses çalınamıyor",
    playbackNetworkPaused = "Ağ bağlantısı başarısız — oynatma duraklatıldı",
    searchScopeAll = "Tümü",
    searchScopeLocal = "Kitaplığım",
    searchScopePodcasts = "Podcastler",
    searchScopeMusicRadio = "Müzik & Radyo",
    unifiedSearchHint = "Şarkı, podcast, SoundCloud, radyo ara veya bağlantı yapıştır...",
    builderSheetTitle = "Yeni Çalma Listesi / Kaynak",
    builderTabLocalSmart = "Akıllı / Yerel",
    builderTabOnlineLink = "Çevrimiçi Bağlantı",
    builderTabCatalog = "Katalog & Arama",
    unifiedHubMenu = "Liste Oluştur & Kaynak Keşfet",
)

val ArabicFeedStrings = FeedStrings(
    catFeatured = "الكل",
    catTech = "تقنية وبرمجة",
    catStoryHistory = "قصص وتاريخ",
    catScienceMind = "علوم وكتب",
    catBusiness = "أعمال واقتصاد",
    catMusicArts = "موسيقى وفنون",
    catNewsCulture = "أخبار وثقافة",
    catTelegramGithub = "تيليجرام وجيتهاب",
    langAll = "كل اللغات",
    discoverPodcastsMenu = "استكشاف البودكاست",
    addFeedMenu = "إضافة RSS / Telegram / GitHub",
    finderTitle = "الباحث عن البودكاست والمصادر",
    subscribeBtn = "إضافة",
    subscribedBtn = "تمت الإضافة",
    openTabBtn = "فتح",
    refreshNowBtn = "تحديث",
    refreshingLabel = "جاري التحقق...",
    syncIntervalManual = "يدوي فقط",
    syncIntervalHours = { h -> "كل ${h} س" },
    syncIntervalWeekly = "أسبوعياً",
    playbackOfflineError = "لا يوجد اتصال بالإنترنت — تعذر بث الصوت عبر الشبكة",
    playbackNetworkPaused = "فشل اتصال الشبكة — تم إيقاف التشغيل مؤقتاً",
    searchScopeAll = "الكل",
    searchScopeLocal = "مكتبتي",
    searchScopePodcasts = "البودكاست",
    searchScopeMusicRadio = "موسيقى وراديو",
    unifiedSearchHint = "ابحث عن أغاني، بودكاست، راديو أو الصق رابطاً...",
    builderSheetTitle = "إنشاء قائمة / مصدر جديد",
    builderTabLocalSmart = "ذكية / محلية",
    builderTabOnlineLink = "رابط مباشر",
    builderTabCatalog = "الدليل والبحث",
    unifiedHubMenu = "إنشاء قائمة واستكشاف المصادر",
)
