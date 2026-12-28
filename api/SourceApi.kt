package com.example.core.source

/** Bump on any change to this file: bundles are compiled against it. */
const val SOURCE_API_VERSION = 2

data class SourceSeries(
    val url: String,
    val title: String,
    val coverUrl: String? = null,
    val description: String? = null
)

data class SourceSeriesPage(val series: List<SourceSeries>, val hasNextPage: Boolean)

data class SourceChapter(
    val url: String,
    val name: String,
    val number: Float? = null,
    val scanlator: String? = null
)

data class SourcePage(val imageUrl: String, val headers: Map<String, String> = emptyMap())

interface Source {
    val id: String
    val name: String

    suspend fun search(query: String, page: Int): SourceSeriesPage
    suspend fun details(series: SourceSeries): SourceSeries
    suspend fun chapters(series: SourceSeries): List<SourceChapter>
    suspend fun pages(chapter: SourceChapter): List<SourcePage>
}
