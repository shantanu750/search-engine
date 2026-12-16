package com.shantanu.search.crawler;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/** Decides whether the crawler may fetch a URL, following the site's robots.txt. */
@Component
public class RobotsTxtChecker {

    public static final String USER_AGENT = "ShantanuSearchBot";

    public record Rules(List<String> allow, List<String> disallow, long crawlDelayMs) {
        public static final Rules ALLOW_ALL = new Rules(List.of(), List.of(), 0);
        public static final Rules DISALLOW_ALL = new Rules(List.of(), List.of("/"), 0);

        /** The longest matching rule wins; on a tie, Allow wins. */
        public boolean isAllowed(String pathAndQuery) {
            int bestDisallow = longestMatch(disallow, pathAndQuery);
            if (bestDisallow < 0) return true;
            return longestMatch(allow, pathAndQuery) >= bestDisallow;
        }

        private static int longestMatch(List<String> patterns, String path) {
            int best = -1;
            for (String p : patterns) {
                if (RobotsTxtChecker.matches(p, path)) best = Math.max(best, p.length());
            }
            return best;
        }
    }

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    private final Map<String, Rules> cache = new ConcurrentHashMap<>();

    public boolean isAllowed(String url) {
        URI u = URI.create(url);
        String path = (u.getRawPath() == null || u.getRawPath().isEmpty()) ? "/" : u.getRawPath();
        if (u.getRawQuery() != null) path += "?" + u.getRawQuery();
        return rulesFor(url).isAllowed(path);
    }

    public long crawlDelayMs(String url) {
        return rulesFor(url).crawlDelayMs();
    }

    Rules rulesFor(String url) {
        URI u = URI.create(url);
        String origin = u.getScheme() + "://" + u.getRawAuthority();
        Rules cached = cache.get(origin);
        if (cached != null) return cached;
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(origin + "/robots.txt"))
                    .timeout(Duration.ofSeconds(10))
                    .header("User-Agent", USER_AGENT)
                    .GET().build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            int status = res.statusCode();
            Rules rules;
            if (status == 200) rules = parse(res.body(), USER_AGENT);
            else if (status >= 400 && status < 500) rules = Rules.ALLOW_ALL;
            else return Rules.DISALLOW_ALL;
            cache.put(origin, rules);
            return rules;
        } catch (IOException e) {
            return Rules.DISALLOW_ALL;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Rules.DISALLOW_ALL;
        }
    }

    /** Parses robots.txt text. Rules for our own agent beat the "*" rules. */
    public static Rules parse(String body, String agent) {
        String me = agent.toLowerCase(Locale.ROOT);
        List<String> specAllow = new ArrayList<>(), specDisallow = new ArrayList<>();
        List<String> starAllow = new ArrayList<>(), starDisallow = new ArrayList<>();
        long specDelay = 0, starDelay = 0;
        boolean specSeen = false;

        List<String> agents = new ArrayList<>();
        boolean inRules = false;

        for (String raw : body.split("\\R")) {
            String line = raw;
            int hash = line.indexOf('#');
            if (hash >= 0) line = line.substring(0, hash);
            line = line.trim();
            int colon = line.indexOf(':');
            if (colon < 0) continue;
            String field = line.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            String value = line.substring(colon + 1).trim();

            if (field.equals("user-agent")) {
                if (inRules) { agents.clear(); inRules = false; }
                agents.add(value.toLowerCase(Locale.ROOT));
                continue;
            }
            if (!field.equals("allow") && !field.equals("disallow") && !field.equals("crawl-delay")) continue;
            inRules = true;

            boolean forStar = agents.contains("*");
            boolean forMe = agents.stream().anyMatch(a -> !a.equals("*") && !a.isEmpty() && me.contains(a));
            if (forMe) specSeen = true;

            if (field.equals("crawl-delay")) {
                try {
                    long ms = (long) (Double.parseDouble(value) * 1000);
                    if (forMe) specDelay = ms;
                    if (forStar) starDelay = ms;
                } catch (NumberFormatException ignored) { }
            } else if (!value.isEmpty()) {
                boolean allow = field.equals("allow");
                if (forMe) (allow ? specAllow : specDisallow).add(value);
                if (forStar) (allow ? starAllow : starDisallow).add(value);
            }
        }
        return specSeen ? new Rules(specAllow, specDisallow, specDelay)
                        : new Rules(starAllow, starDisallow, starDelay);
    }

    /** Matches a robots pattern ('*' = anything, trailing '$' = end of URL) against a path. */
    static boolean matches(String pattern, String path) {
        boolean anchoredEnd = pattern.endsWith("$");
        String p = anchoredEnd ? pattern.substring(0, pattern.length() - 1) : pattern;
        StringBuilder re = new StringBuilder("^");
        String[] parts = p.split("\\*", -1);
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) re.append(".*");
            re.append(Pattern.quote(parts[i]));
        }
        if (anchoredEnd) re.append("$");
        return Pattern.compile(re.toString()).matcher(path).find();
    }
}
