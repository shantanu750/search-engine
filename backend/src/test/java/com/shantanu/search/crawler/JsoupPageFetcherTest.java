package com.shantanu.search.crawler;

import static org.junit.jupiter.api.Assertions.*;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;

class JsoupPageFetcherTest {

    @Test
    void stripsScriptsTemplatesNavAndFooterWithoutLosingMainText() {
        String html = """
                <html lang="en">
                <body>
                  <nav><a href="/docs">Docs</a><a href="/login">Login</a></nav>
                  <script type="application/json">{"duplicateOf":"head:data-ai-metadata"}</script>
                  <template><div>hidden template json</div></template>
                  <style>.foo { color: red; }</style>
                  <noscript>Enable JavaScript</noscript>
                  <main><h1>Redis Data Types</h1><p>Strings, hashes, lists, and sets.</p></main>
                  <footer>Copyright 2026</footer>
                </body>
                </html>
                """;

        Document doc = Jsoup.parse(html, "https://redis.io/");
        String text = JsoupPageFetcher.extractCleanText(doc);

        assertTrue(text.contains("Redis Data Types"));
        assertTrue(text.contains("Strings, hashes, lists, and sets."));
        assertFalse(text.contains("data-ai-metadata"));
        assertFalse(text.contains("hidden template json"));
        assertFalse(text.contains("Login"));
        assertFalse(text.contains("Copyright 2026"));
        // Original document still keeps nav links intact
        assertEquals(2, doc.select("a[href]").size());
    }
}
