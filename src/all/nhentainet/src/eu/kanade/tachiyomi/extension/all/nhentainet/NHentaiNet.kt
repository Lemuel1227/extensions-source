package eu.kanade.tachiyomi.extension.all.nhentainet

import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import uy.kohesive.injekt.injectLazy

class NHentaiNet : HttpSource() {

    override val name = "NHentai (.net)"
    override val baseUrl = "https://nhentai.net"
    override val lang = "all"
    override val supportsLatest = true

    private val json: Json by injectLazy()

    override val client: OkHttpClient = network.cloudflareClient

    private val idRegex = Regex("""/g/(\d+)""")

    override fun popularMangaRequest(page: Int): Request =
        searchUrl("pages:>0", page, "popular")

    override fun popularMangaParse(response: Response): MangasPage = parseList(response)

    override fun latestUpdatesRequest(page: Int): Request =
        GET("$baseUrl/api/galleries/all?page=$page", headers)

    override fun latestUpdatesParse(response: Response): MangasPage = parseList(response)

    override fun searchMangaRequest(page: Int, query: String, filters: FilterList): Request {
        val q = query.trim()
        if (q.matches(Regex("""\d{1,7}"""))) {
            return GET("$baseUrl/api/gallery/$q#id", headers)
        }
        val sort = (filters.firstOrNull { it is SortFilter } as? SortFilter)?.value ?: "date"
        return searchUrl(q.ifEmpty { "pages:>0" }, page, sort)
    }

    override fun searchMangaParse(response: Response): MangasPage {
        if (response.request.url.fragment == "id") {
            val g = json.decodeFromString<Gallery>(response.body.string())
            return MangasPage(listOf(g.toSManga()), false)
        }
        return parseList(response)
    }

    private fun searchUrl(query: String, page: Int, sort: String): Request {
        val url = "$baseUrl/api/galleries/search".toHttpUrl().newBuilder()
            .addQueryParameter("query", query)
            .addQueryParameter("page", page.toString())
            .addQueryParameter("sort", sort)
            .build()
        return GET(url, headers)
    }

    private fun parseList(response: Response): MangasPage {
        val result = json.decodeFromString<SearchResult>(response.body.string())
        val page = response.request.url.queryParameter("page")?.toIntOrNull() ?: 1
        return MangasPage(result.result.map { it.toSManga() }, page < result.numPages)
    }

    private fun apiRequest(url: String): Request {
        val id = idRegex.find(url)?.groupValues?.get(1)
            ?: throw Exception("Invalid gallery URL: $url")
        return GET("$baseUrl/api/gallery/$id", headers)
    }

    override fun mangaDetailsRequest(manga: SManga): Request = apiRequest(manga.url)

    override fun getMangaUrl(manga: SManga): String = baseUrl + manga.url

    override fun mangaDetailsParse(response: Response): SManga =
        json.decodeFromString<Gallery>(response.body.string()).toSManga(full = true)

    override fun chapterListRequest(manga: SManga): Request = apiRequest(manga.url)

    override fun chapterListParse(response: Response): List<SChapter> {
        val g = json.decodeFromString<Gallery>(response.body.string())
        return listOf(
            SChapter.create().apply {
                url = "/g/${g.id}/"
                name = "Chapter"
                date_upload = g.uploadDate * 1000L
                chapter_number = 1f
            },
        )
    }

    override fun getChapterUrl(chapter: SChapter): String = baseUrl + chapter.url

    override fun pageListRequest(chapter: SChapter): Request = apiRequest(chapter.url)

    override fun pageListParse(response: Response): List<Page> {
        val g = json.decodeFromString<Gallery>(response.body.string())
        return g.images.pages.mapIndexed { i, img ->
            Page(i, imageUrl = "https://i.nhentai.net/galleries/${g.mediaId}/${i + 1}.${ext(img.t)}")
        }
    }

    override fun imageUrlParse(response: Response): String =
        throw UnsupportedOperationException("Not used")

    override fun getFilterList() = FilterList(SortFilter())

    private class SortFilter : Filter.Select<String>(
        "Sort by",
        arrayOf("Recent", "Popular: all time", "Popular: month", "Popular: week", "Popular: today"),
    ) {
        val value: String
            get() = arrayOf("date", "popular", "popular-month", "popular-week", "popular-today")[state]
    }

    private fun ext(t: String) = when (t) {
        "j" -> "jpg"
        "p" -> "png"
        "g" -> "gif"
        "w" -> "webp"
        else -> "jpg"
    }

    private fun Gallery.toSManga(full: Boolean = false): SManga = SManga.create().apply {
        url = "/g/$id/"
        title = this@toSManga.title.pretty ?: this@toSManga.title.english
            ?: this@toSManga.title.japanese ?: "Gallery $id"
        thumbnail_url = "https://t.nhentai.net/galleries/$mediaId/cover.${ext(images.cover.t)}"
        status = SManga.COMPLETED
        initialized = full
        if (full) {
            artist = tags.filter { it.type == "artist" }.joinToString { it.name }.ifEmpty { null }
            author = artist
            genre = tags.filter { it.type == "tag" }.joinToString { it.name }.ifEmpty { null }
            description = buildString {
                this@toSManga.title.japanese?.let { appendLine(it) }
                tags.filter { it.type == "parody" }.takeIf { it.isNotEmpty() }
                    ?.let { appendLine("Parodies: " + it.joinToString { t -> t.name }) }
                tags.filter { it.type == "character" }.takeIf { it.isNotEmpty() }
                    ?.let { appendLine("Characters: " + it.joinToString { t -> t.name }) }
                tags.filter { it.type == "language" }.takeIf { it.isNotEmpty() }
                    ?.let { appendLine("Languages: " + it.joinToString { t -> t.name }) }
                append("Pages: $numPages\nID: #$id")
            }
        }
    }

    @Serializable
    private class SearchResult(
        val result: List<Gallery> = emptyList(),
        @kotlinx.serialization.SerialName("num_pages") val numPages: Int = 1,
    )

    @Serializable
    private class Gallery(
        val id: Int,
        @kotlinx.serialization.SerialName("media_id") val mediaId: String,
        val title: Title,
        val images: Images,
        val tags: List<Tag> = emptyList(),
        @kotlinx.serialization.SerialName("num_pages") val numPages: Int = 0,
        @kotlinx.serialization.SerialName("upload_date") val uploadDate: Long = 0,
    )

    @Serializable
    private class Title(val english: String? = null, val japanese: String? = null, val pretty: String? = null)

    @Serializable
    private class Images(val pages: List<Img> = emptyList(), val cover: Img)

    @Serializable
    private class Img(val t: String)

    @Serializable
    private class Tag(val type: String, val name: String)
}
