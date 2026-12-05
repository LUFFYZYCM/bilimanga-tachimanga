import io.github.keiyoushi.gradle.api.ContentWarning

plugins {
    alias(kei.plugins.extension)
}

keiyoushi {
    name = "BiliManga"
    versionCode = 1
    contentWarning = ContentWarning.MIXED
    libVersion = "1.6"

    source {
        name = "哔哩漫画"
        lang = "zh"
        baseUrl = "https://www.bilimanga.net"
    }

    deeplink {
        path("/detail/.*\\.html")
    }
}
