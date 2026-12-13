package eu.kanade.tachiyomi.extension.all.nhentainet

import keiyoushi.source.model.MangasPage
import keiyoushi.source.model.Page
import keiyoushi.source.model.SChapter
import keiyoushi.source.model.SManga
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
class SearchDto(
    private val result: List<GalleryListItemDto>,
    @SerialName("per_page") private val perPage: Int = 25,
    private val total: Int? = null,
) {
    fun toMangasPage(page: Int, cdn: CdnConfigDto) =
        MangasPage(
            result.map { it.toSManga(cdn) },
            total?.let { page * perPage < it } ?: (result.size == perPage),
        )
}

@Serializable
class GalleryListItemDto(
    private val id: Int,
    @SerialName("english_title") private val englishTitle: String,
    private val thumbnail: String,
) {
    fun toSManga(cdn: CdnConfigDto) = SManga(
        url = id.toString(),
        title = englishTitle,
        thumbnailUrl = cdn.thumbnailUrl(thumbnail),
        status = SManga.Status.COMPLETED,
    )
}

@Serializable
class GalleryDto(
    private val id: Int,
    private val title: TitleDto,
    private val thumbnail: ImageDto,
    private val pages: List<PageDto> = emptyList(),
    private val tags: List<TagDto>,
    @SerialName("num_pages") private val numPages: Int,
    @SerialName("upload_date") private val uploadDate: Long,
) {
    fun toSManga(cdn: CdnConfigDto) = SManga(
        url = id.toString(),
        title = title.pretty,
        thumbnailUrl = cdn.thumbnailUrl(thumbnail.path),
        status = SManga.Status.COMPLETED,
    )

    fun toSMangaDetails(cdn: CdnConfigDto) = toSManga(cdn).apply {
        artist = tagNames("artist")
        author = artist
        genre = tagNames("tag")
        description = buildString {
            this@GalleryDto.title.japanese?.let { appendLine(it) }
            tagNames("parody")?.let { appendLine("Parodies: $it") }
            tagNames("character")?.let { appendLine("Characters: $it") }
            tagNames("language")?.let { appendLine("Languages: $it") }
            append("Pages: $numPages\nID: #$id")
        }
        initialized = true
    }

    fun toChapter() = SChapter(
        url = id.toString(),
        name = "Chapter",
        chapterNumber = 1f,
        dateUpload = uploadDate * 1000L,
    )

    fun toPages(cdn: CdnConfigDto) = pages.mapIndexed { index, page ->
        Page(index, imageUrl = cdn.imageUrl(page.path))
    }

    private fun tagNames(type: String) = tags.filter { it.type == type }
        .joinToString { it.name }
        .ifEmpty { null }
}

@Serializable
class TitleDto(
    val english: String,
    val japanese: String? = null,
    val pretty: String,
)

@Serializable
class ImageDto(
    val path: String,
)

@Serializable
class PageDto(
    val path: String,
)

@Serializable
class TagDto(
    val type: String,
    val name: String,
)

@Serializable
class CdnConfigDto(
    @SerialName("image_servers") private val imageServers: List<String>,
    @SerialName("thumb_servers") private val thumbServers: List<String>,
) {
    fun imageUrl(path: String) = "${imageServers.first().trimEnd('/')}/${path.trimStart('/')}"

    fun thumbnailUrl(path: String) = "${thumbServers.first().trimEnd('/')}/${path.trimStart('/')}"
}
