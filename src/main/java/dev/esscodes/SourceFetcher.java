package dev.esscodes;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/** Polls the URLs in the settings and feeds anything code-shaped into the CodeManager. */
public final class SourceFetcher {
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private static long nextPoll;
    public static volatile String lastStatus = "Idle";

    private SourceFetcher() {}

    public static void pollNow() {
        nextPoll = 0;
    }

    public static void tick() {
        Config c = Config.get();
        long now = System.currentTimeMillis();
        if (c.sourceUrls.isEmpty() || now < nextPoll) return;
        nextPoll = now + Math.max(1, c.pollMinutes) * 60_000L;

        for (String url : c.sourceUrls) {
            if (url.isBlank()) continue;
            try {
                HttpRequest req = HttpRequest.newBuilder(URI.create(url.trim()))
                        .timeout(Duration.ofSeconds(15))
                        .header("User-Agent", "EssCodes/1.0")
                        .GET().build();
                HTTP.sendAsync(req, HttpResponse.BodyHandlers.ofString()).whenComplete((res, err) -> {
                    if (err != null) {
                        lastStatus = "Failed: " + url;
                        return;
                    }
                    String body = res.body();
                    if (body.length() > 500_000) body = body.substring(0, 500_000);
                    int added = 0;
                    for (String code : CodeManager.extract(body)) {
                        if (CodeManager.submit(code, url)) added++;
                    }
                    lastStatus = "Checked " + url + " (" + added + " new)";
                });
            } catch (Exception e) {
                lastStatus = "Bad URL: " + url;
            }
        }
    }
}
