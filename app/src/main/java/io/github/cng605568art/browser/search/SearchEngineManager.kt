// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.search

import android.net.Uri
import android.util.Xml
import io.github.cng605568art.browser.core.await
import io.github.cng605568art.browser.settings.CustomSearchEngine
import io.github.cng605568art.browser.settings.SettingsRepository
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoWebExecutor
import org.mozilla.geckoview.WebRequest
import org.mozilla.geckoview.WebRequestError
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException

data class SearchEngine(
    val id: String,
    val name: String,
    val urlTemplate: String,
    val isCustom: Boolean,
) {
    fun searchUrl(query: String): String = urlTemplate.replace(QUERY_PLACEHOLDER, Uri.encode(query))

    companion object {
        const val QUERY_PLACEHOLDER = "%s"
    }
}

/** Thrown with a message that can be shown to the user as-is. */
class SearchEngineException(message: String) : Exception(message)

class SearchEngineManager(
    private val settings: SettingsRepository,
    runtime: GeckoRuntime,
    scope: CoroutineScope,
) {
    private val executor = GeckoWebExecutor(runtime)

    val engines: StateFlow<List<SearchEngine>> = settings.settings
        .map { all(it.customSearchEngines) }
        .stateIn(scope, SharingStarted.Eagerly, all(settings.current.customSearchEngines))

    val current: StateFlow<SearchEngine> = settings.settings
        .map { resolve(it.searchEngineId, it.customSearchEngines) }
        .stateIn(scope, SharingStarted.Eagerly, resolve(settings.current.searchEngineId, settings.current.customSearchEngines))

    fun select(id: String) {
        settings.update { it.copy(searchEngineId = id) }
    }

    /** Adds a URL-template engine such as a SearXNG instance: `https://searx.example/search?q=%s`. */
    fun addCustom(name: String, template: String): SearchEngine {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) throw SearchEngineException("Give the search engine a name.")
        val cleanTemplate = normalizeTemplate(template.trim())
        val engine = CustomSearchEngine(id = "custom-${UUID.randomUUID()}", name = cleanName, urlTemplate = cleanTemplate)
        settings.update { it.copy(customSearchEngines = it.customSearchEngines + engine) }
        return SearchEngine(engine.id, engine.name, engine.urlTemplate, isCustom = true)
    }

    fun remove(id: String) {
        settings.update { current ->
            current.copy(
                customSearchEngines = current.customSearchEngines.filterNot { it.id == id },
                searchEngineId = if (current.searchEngineId == id) DEFAULT_ID else current.searchEngineId,
            )
        }
    }

    /**
     * Reads an OpenSearch description (the XML file sites link with
     * `<link rel="search" type="application/opensearchdescription+xml">`) and adds its engine.
     * Must be called from the main thread.
     */
    suspend fun addFromOpenSearch(descriptionUrl: String): SearchEngine {
        val url = descriptionUrl.trim()
        if (!url.startsWith("https://") && !url.startsWith("http://")) {
            throw SearchEngineException("Enter the full address of the OpenSearch description (https://…).")
        }
        val request = WebRequest.Builder(url)
            .header("Accept", "application/opensearchdescription+xml, application/xml, text/xml")
            .build()
        val response = try {
            executor.fetch(request).await()
        } catch (e: WebRequestError) {
            throw SearchEngineException("Couldn't download the description (network error ${e.code}).")
        } catch (e: IllegalArgumentException) {
            throw SearchEngineException("That address isn't valid.")
        }
        if (response == null || response.statusCode !in 200..299) {
            throw SearchEngineException("The server answered with status ${response?.statusCode ?: "unknown"}.")
        }
        val body = response.body ?: throw SearchEngineException("The server sent an empty description.")
        val (name, template) = withContext(Dispatchers.IO) {
            try {
                body.use { parseOpenSearch(it) }
            } catch (e: XmlPullParserException) {
                throw SearchEngineException("That file isn't a valid OpenSearch description.")
            } catch (e: IOException) {
                throw SearchEngineException("Couldn't read the description: ${e.message}")
            }
        }
        return addCustom(name, template)
    }

    private fun parseOpenSearch(stream: InputStream): Pair<String, String> {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(stream, null)
        var shortName: String? = null
        var template: String? = null
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (parser.name.substringAfter(':')) {
                    "ShortName" -> shortName = parser.nextText().trim()
                    "Url" -> {
                        val type = parser.getAttributeValue(null, "type")
                        val method = parser.getAttributeValue(null, "method") ?: "get"
                        if (type == "text/html" && method.equals("get", ignoreCase = true) && template == null) {
                            template = parser.getAttributeValue(null, "template")
                        }
                    }
                }
            }
            event = parser.next()
        }
        val foundTemplate = template
            ?: throw SearchEngineException("The description has no web search address (text/html, GET).")
        return (shortName?.takeIf { it.isNotEmpty() } ?: Uri.parse(foundTemplate).host ?: "Search") to foundTemplate
    }

    private fun normalizeTemplate(template: String): String {
        if (!template.startsWith("https://") && !template.startsWith("http://")) {
            throw SearchEngineException("The search address must start with https:// or http://")
        }
        var result = template.replace("{searchTerms}", SearchEngine.QUERY_PLACEHOLDER)
        result = result.replace("{inputEncoding}", "UTF-8").replace("{outputEncoding}", "UTF-8")
        result = result.replace(optionalParameter, "")
        if (requiredParameter.containsMatchIn(result)) {
            throw SearchEngineException("This engine needs parameters the browser can't fill in: ${requiredParameter.find(result)?.value}")
        }
        if (!result.contains(SearchEngine.QUERY_PLACEHOLDER)) {
            throw SearchEngineException("Put %s in the address where the search words go.")
        }
        return result
    }

    private fun resolve(id: String, custom: List<CustomSearchEngine>): SearchEngine =
        all(custom).firstOrNull { it.id == id } ?: builtIn.first { it.id == DEFAULT_ID }

    private fun all(custom: List<CustomSearchEngine>): List<SearchEngine> =
        builtIn + custom.map { SearchEngine(it.id, it.name, it.urlTemplate, isCustom = true) }

    companion object {
        const val DEFAULT_ID = "duckduckgo"

        // Android's ICU regex engine rejects an unescaped '}', unlike desktop Java.
        private val optionalParameter = Regex("\\{[A-Za-z:]+\\?\\}")
        private val requiredParameter = Regex("\\{[A-Za-z:]+\\}")

        val builtIn = listOf(
            SearchEngine("startpage", "Startpage", "https://www.startpage.com/sp/search?query=%s", isCustom = false),
            SearchEngine("duckduckgo", "DuckDuckGo", "https://duckduckgo.com/?q=%s", isCustom = false),
            SearchEngine("brave", "Brave Search", "https://search.brave.com/search?q=%s", isCustom = false),
            SearchEngine("google", "Google", "https://www.google.com/search?q=%s", isCustom = false),
        )
    }
}
