package cn.hanabi.account;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URI;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import net.minecraft.util.Session;

/** Microsoft device authorization followed by Xbox Live, XSTS and Minecraft Services. */
final class MicrosoftLogin {
    // Public client identifier published in PrismLauncher/PrismLauncher CMakeLists.txt.
    static final String PRISM_CLIENT_ID = "c36a9fb6-4f2a-41ff-90bd-ae7cc92031eb";

    static String clientForNewAccount(String override) throws Failure {
        if (override == null || override.trim().isEmpty()) return PRISM_CLIENT_ID;
        String id = override.trim();
        if (!AccountStore.validClient(id)) throw new Failure("appConfig");
        return id;
    }

    private static final String MICROSOFT = "https://login.microsoftonline.com/consumers/oauth2/v2.0/";
    private static final String SERVICES = "https://api.minecraftservices.com";
    private static final String SCOPE = "XboxLive.SignIn XboxLive.offline_access";

    interface Transport {
        Reply request(String url, String type, String body, String bearer) throws IOException;
    }

    static final class Reply {
        final int status;
        final JsonObject json;

        Reply(int status, JsonObject json) {
            this.status = status;
            this.json = json;
        }

        JsonObject checked(String service) throws Failure {
            if (status >= 200 && status < 300) return json;
            throw new Failure("service", service, status);
        }
    }

    static final class Failure extends IOException {
        final String key;
        final Object[] args;

        Failure(String key, Object... args) {
            super(key);
            this.key = key;
            this.args = args;
        }
    }

    static final class Result {
        final AccountStore.Account account;
        final Session session;

        Result(AccountStore.Account account, String token) {
            this.account = account;
            this.session = new Session(account.name, account.id, token, "mojang");
        }
    }

    static final class Challenge {
        final String url, code;

        Challenge(JsonObject json) throws Failure {
            code = string(json, "user_code");
            url = string(json, "verification_uri");
            try {
                URI uri = URI.create(url);
                String host = uri.getHost();
                if ("https".equalsIgnoreCase(uri.getScheme()) && uri.getUserInfo() == null && uri.getPort() == -1
                        && ("microsoft.com".equalsIgnoreCase(host) || "www.microsoft.com".equalsIgnoreCase(host)
                        || "login.microsoftonline.com".equalsIgnoreCase(host))) return;
            } catch (IllegalArgumentException ignored) {}
            throw new Failure("response");
        }
    }

    private final Transport http;

    MicrosoftLogin(Transport http) {
        this.http = http;
    }

    static MicrosoftLogin online(Proxy proxy) {
        return new MicrosoftLogin((url, type, body, bearer) -> {
            HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection(proxy);
            try {
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(10000);
                connection.setReadTimeout(15000);
                connection.setUseCaches(false);
                connection.setRequestProperty("Accept", "application/json");
                if (bearer != null) connection.setRequestProperty("Authorization", "Bearer " + bearer);
                if (url.startsWith("https://user.auth.xboxlive.com/") || url.startsWith("https://xsts.auth.xboxlive.com/"))
                    connection.setRequestProperty("x-xbl-contract-version", "1");
                if (body != null) {
                    connection.setRequestMethod("POST");
                    connection.setDoOutput(true);
                    connection.setRequestProperty("Content-Type", type);
                    byte[] data = body.getBytes(StandardCharsets.UTF_8);
                    connection.setFixedLengthStreamingMode(data.length);
                    try (OutputStream out = connection.getOutputStream()) { out.write(data); }
                }
                int status = connection.getResponseCode();
                boolean ok = status >= 200 && status < 300;
                try (InputStream in = ok ? connection.getInputStream() : connection.getErrorStream()) {
                    if (in != null) {
                        try {
                            JsonElement json = new JsonParser().parse(new InputStreamReader(in, StandardCharsets.UTF_8));
                            if (json.isJsonObject()) return new Reply(status, json.getAsJsonObject());
                        } catch (com.google.gson.JsonParseException invalid) {
                            // Keep the HTTP status for proxies and services returning HTML errors.
                        }
                    }
                    if (ok) throw new Failure("response");
                    return new Reply(status, new JsonObject());
                }
            } finally {
                connection.disconnect();
            }
        });
    }

    Result signIn(String client, Consumer<Challenge> showCode) throws IOException, InterruptedException {
        JsonObject challenge = form("devicecode", "client_id", client, "scope", SCOPE).checked("Microsoft");
        String device = string(challenge, "device_code");
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(positiveSeconds(challenge, "expires_in"));
        long interval = challenge.has("interval") ? positiveSeconds(challenge, "interval") : 5;
        showCode.accept(new Challenge(challenge));
        while (true) {
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) throw new Failure("expired");
            TimeUnit.NANOSECONDS.sleep(Math.min(remaining, TimeUnit.SECONDS.toNanos(interval)));
            if (System.nanoTime() >= deadline) throw new Failure("expired");
            Reply reply = form("token", "client_id", client, "grant_type", "urn:ietf:params:oauth:grant-type:device_code",
                    "device_code", device);
            if (reply.status == 200) return minecraft(client, reply.json, null);
            String error = optional(reply.json, "error");
            if ("slow_down".equals(error)) interval += 5;
            else if ("authorization_declined".equals(error) || "access_denied".equals(error)) throw new Failure("denied");
            else if ("expired_token".equals(error)) throw new Failure("expired");
            else if (!"authorization_pending".equals(error)) reply.checked("Microsoft");
        }
    }

    Result refresh(AccountStore.Account account) throws IOException, InterruptedException {
        Reply reply = form("token", "client_id", account.clientId, "grant_type", "refresh_token",
                "refresh_token", account.refreshToken, "scope", SCOPE);
        if ("invalid_grant".equals(optional(reply.json, "error"))) throw new Failure("reauthorize");
        Result result = minecraft(account.clientId, reply.checked("Microsoft"), account.refreshToken);
        if (!account.id.equals(result.account.id)) throw new Failure("identity");
        return result;
    }

    private Result minecraft(String client, JsonObject msa, String previousRefresh) throws IOException, InterruptedException {
        String refresh = optional(msa, "refresh_token");
        if (refresh.isEmpty()) refresh = previousRefresh;
        if (refresh == null || refresh.isEmpty()) throw new Failure("response");
        JsonObject properties = new JsonObject();
        properties.addProperty("AuthMethod", "RPS");
        properties.addProperty("SiteName", "user.auth.xboxlive.com");
        properties.addProperty("RpsTicket", "d=" + string(msa, "access_token"));
        JsonObject user = xbox("https://user.auth.xboxlive.com/user/authenticate", "http://auth.xboxlive.com", properties);
        JsonArray tokens = new JsonArray();
        tokens.add(new JsonPrimitive(string(user, "Token")));
        JsonObject xstsProperties = new JsonObject();
        xstsProperties.addProperty("SandboxId", "RETAIL");
        xstsProperties.add("UserTokens", tokens);
        JsonObject xsts = xbox("https://xsts.auth.xboxlive.com/xsts/authorize", "rp://api.minecraftservices.com/", xstsProperties);
        String hash = userHash(xsts);
        if (!hash.equals(userHash(user))) throw new Failure("identity");

        JsonObject payload = new JsonObject();
        payload.addProperty("xtoken", "XBL3.0 x=" + hash + ";" + string(xsts, "Token"));
        payload.addProperty("platform", "PC_LAUNCHER");
        Reply login = request(SERVICES + "/launcher/login", "application/json", payload.toString(), null);
        if (login.status == 403) throw new Failure("appDenied");
        String token = string(login.checked("Minecraft"), "access_token");
        JsonObject license = request(SERVICES + "/entitlements/license?requestId=" + UUID.randomUUID(), null, null, token)
                .checked("Minecraft");
        if (!license.has("items") || !license.get("items").isJsonArray()) throw new Failure("response");
        boolean playable = false;
        for (JsonElement item : license.getAsJsonArray("items")) {
            if (!item.isJsonObject()) continue;
            String name = optional(item.getAsJsonObject(), "name");
            if ("game_minecraft".equals(name) || "product_minecraft".equals(name)) playable = true;
        }
        if (!playable) throw new Failure("license");
        Reply profile = request(SERVICES + "/minecraft/profile", null, null, token);
        if (profile.status == 404) throw new Failure("profile");
        JsonObject player = profile.checked("Minecraft");
        return new Result(AccountStore.Account.of(string(player, "id"), string(player, "name"), client, refresh,
                activeSkinHash(player)), token);
    }

    private static String activeSkinHash(JsonObject profile) {
        if (!profile.has("skins") || !profile.get("skins").isJsonArray()) return null;
        for (JsonElement element : profile.getAsJsonArray("skins")) {
            if (!element.isJsonObject()) continue;
            JsonObject skin = element.getAsJsonObject();
            if (!"ACTIVE".equals(optional(skin, "state"))) continue;
            String url = optional(skin, "url");
            if (url.matches("https?://textures\\.minecraft\\.net/texture/[a-f0-9]{32,64}"))
                return url.substring(url.lastIndexOf('/') + 1);
        }
        return null;
    }

    private JsonObject xbox(String url, String party, JsonObject properties) throws IOException, InterruptedException {
        JsonObject payload = new JsonObject();
        payload.addProperty("RelyingParty", party);
        payload.addProperty("TokenType", "JWT");
        payload.add("Properties", properties);
        Reply reply = request(url, "application/json", payload.toString(), null);
        if (reply.status == 401 && reply.json.has("XErr")) {
            String code = optional(reply.json, "XErr");
            if ("2148916233".equals(code)) throw new Failure("xboxProfile");
            if ("2148916238".equals(code) || "2148916229".equals(code)) throw new Failure("xboxFamily");
        }
        return reply.checked("Xbox Live");
    }

    private static String userHash(JsonObject token) throws Failure {
        try {
            return string(token.getAsJsonObject("DisplayClaims").getAsJsonArray("xui").get(0).getAsJsonObject(), "uhs");
        } catch (RuntimeException malformed) {
            throw new Failure("response");
        }
    }

    private Reply form(String path, String... fields) throws IOException, InterruptedException {
        StringBuilder body = new StringBuilder();
        for (int i = 0; i < fields.length; i += 2) {
            if (i > 0) body.append('&');
            body.append(fields[i]).append('=').append(URLEncoder.encode(fields[i + 1], "UTF-8"));
        }
        Reply reply = request(MICROSOFT + path, "application/x-www-form-urlencoded", body.toString(), null);
        String error = optional(reply.json, "error");
        if ("invalid_client".equals(error) || "unauthorized_client".equals(error) || "invalid_scope".equals(error))
            throw new Failure("appConfig");
        return reply;
    }

    private Reply request(String url, String type, String body, String bearer) throws IOException, InterruptedException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
        return http.request(url, type, body, bearer);
    }

    private static int positiveSeconds(JsonObject object, String key) throws Failure {
        try {
            int n = Integer.parseInt(optional(object, key));
            if (n > 0) return n;
        } catch (NumberFormatException ignored) {}
        throw new Failure("response");
    }

    private static String optional(JsonObject object, String key) {
        JsonElement value = object.get(key);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : "";
    }

    private static String string(JsonObject object, String key) throws Failure {
        String value = optional(object, key);
        if (value.isEmpty()) throw new Failure("response");
        return value;
    }
}
