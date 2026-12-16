package com.shantanu.search.crawler;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/** Turns any link found on a page into one canonical absolute URL, so a page is never crawled twice. */
public final class UrlNormalizer {

    private static final Set<String> TRACKING_PARAMS =
            Set.of("utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content", "gclid", "fbclid");

    private UrlNormalizer() {}

    /** @param base the page the link was found on (null if href is already absolute) */
    public static Optional<String> normalize(String base, String href) {
        if (href == null || href.isBlank()) return Optional.empty();
        try {
            URI uri = new URI(href.trim());
            if (base != null) uri = new URI(base).resolve(uri);
            uri = uri.normalize();

            String scheme = uri.getScheme() == null ? null : uri.getScheme().toLowerCase(Locale.ROOT);
            if (!"http".equals(scheme) && !"https".equals(scheme)) return Optional.empty();
            String host = uri.getHost();
            if (host == null) return Optional.empty();

            StringBuilder sb = new StringBuilder(scheme).append("://").append(host.toLowerCase(Locale.ROOT));
            int port = uri.getPort();
            boolean defaultPort = port == -1
                    || (port == 80 && scheme.equals("http"))
                    || (port == 443 && scheme.equals("https"));
            if (!defaultPort) sb.append(':').append(port);

            String path = uri.getRawPath();
            sb.append(path == null || path.isEmpty() ? "/" : path);

            String query = uri.getRawQuery();
            if (query != null && !query.isEmpty()) {
                String kept = Arrays.stream(query.split("&"))
                        .filter(p -> !p.isEmpty())
                        .filter(p -> !TRACKING_PARAMS.contains(p.split("=", 2)[0].toLowerCase(Locale.ROOT)))
                        .sorted()
                        .collect(Collectors.joining("&"));
                if (!kept.isEmpty()) sb.append('?').append(kept);
            }
            return Optional.of(sb.toString());
        } catch (URISyntaxException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
