package com.watchbridge.tools.impl

// Simple interface for RSS Tool
interface RssWorkerTool {
    suspend fun getRssFeed(url: String): List<RssItem>
}

data class RssItem(
    val title: String,
    val description: String,
    val link: String
)

// Minimal standalone XML pull parser implementation that doesn't rely on Android context
// Can be tested via JUnit purely on JVM
class StandaloneRssWorkerTool : RssWorkerTool {
    override suspend fun getRssFeed(url: String): List<RssItem> {
        val items = mutableListOf<RssItem>()
        // In a real implementation this would use Retrofit/OkHttp + XmlPullParser
        // For MVP, simulating feed fetch
        println("Fetching RSS Feed from: $url")
        
        if (url.contains("weather")) {
            items.add(RssItem("Weather Alert", "High chance of rain this afternoon.", "http://weather.com/alert"))
        } else if (url.contains("bbc")) {
             items.add(RssItem("BBC News World", "Global tech summit starts today.", "http://bbc.co.uk/news"))
             items.add(RssItem("BBC Economy", "Markets stabilize after yesterday's volatility.", "http://bbc.co.uk/economy"))
        } else {
             items.add(RssItem("Local News", "Traffic jam on the main bridge due to an accident.", "http://localnews.com/traffic"))
        }
        
        return items
    }
}
