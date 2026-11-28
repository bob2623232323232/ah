package dev.esscodes;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;

/** Posts to a channel with a bot token over Discord's REST API. No gateway connection needed. */
public final class Discord {
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    /** Shown in the Discord tab. */
    public static volatile String lastStatus = "Not tested yet";

    private Discord() {}

    public static boolean configured() {
        Config c = Config.get();
        return !c.botToken.isBlank() && !c.channelId.isBlank();
    }

    public static void postCode(String code, String source) {
        JsonObject embed = new JsonObject();
        embed.addProperty("title", "Working code");
        embed.addProperty("description", "```\n" + code + "\n```");
        embed.addProperty("color", 0x2ECC71);
        embed.addProperty("timestamp", Instant.now().toString());
        JsonObject footer = new JsonObject();
        footer.addProperty("text", source == null || source.isBlank() ? "tested in-game" : "found via " + source);
        embed.add("footer", footer);
        send(null, embed, true);
    }

    public static void postBalance(String text) {
        JsonObject embed = new JsonObject();
        embed.addProperty("title", "Balance update");
        embed.addProperty("description", text);
        embed.addProperty("color", 0xE8731A);
        embed.addProperty("timestamp", Instant.now().toString());
        send(null, embed, false);
    }

    public static void test() {
        JsonObject embed = new JsonObject();
        embed.addProperty("title", "Ess Codes connected");
        embed.addProperty("description", "Test message from the mod. Working codes will show up here.");
        embed.addProperty("color", 0xE8731A);
        send(null, embed, true);
    }

    private static void send(String content, JsonObject embed, boolean allowPing) {
        Config c = Config.get();
        if (!configured()) {
            lastStatus = "Set bot token and channel ID first";
            return;
        }
        JsonObject body = new JsonObject();
        StringBuilder text = new StringBuilder();
        if (content != null) text.append(content);
        if (allowPing && c.pingUserOnPost && !c.userId.isBlank()) {
            text.append("<@").append(c.userId.trim()).append(">");
            JsonObject allowed = new JsonObject();
            JsonArray parse = new JsonArray();
            parse.add("users");
            allowed.add("parse", parse);
            body.add("allowed_mentions", allowed);
        }
        if (text.length() > 0) body.addProperty("content", text.toString());
        if (embed != null) {
            JsonArray arr = new JsonArray();
            arr.add(embed);
            body.add("embeds", arr);
        }

        HttpRequest req = HttpRequest.newBuilder(URI.create("https://discord.com/api/v10/channels/" + c.channelId.trim() + "/messages"))
                .timeout(Duration.ofSeconds(15))
                .header("Authorization", "Bot " + c.botToken.trim())
                .header("Content-Type", "application/json")
                .header("User-Agent", "DiscordBot (https://github.com/esscodes/ess-codes, 1.0.0)")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
                .build();

        lastStatus = "Sending...";
        HTTP.sendAsync(req, HttpResponse.BodyHandlers.ofString()).whenComplete((res, err) -> {
            if (err != null) {
                lastStatus = "Failed: " + err.getMessage();
            } else if (res.statusCode() / 100 == 2) {
                lastStatus = "OK - sent";
            } else if (res.statusCode() == 401) {
                lastStatus = "401: bot token is wrong";
            } else if (res.statusCode() == 403) {
                lastStatus = "403: bot can't post in that channel (invite it / give permissions)";
            } else if (res.statusCode() == 404) {
                lastStatus = "404: channel ID not found";
            } else {
                lastStatus = "Error " + res.statusCode();
            }
        });
    }
}
