package com.kami.qqbot.BilibiliRelated;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** B 站视频/番剧链接、短链、主页资料及动态接口客户端，复用 JDK HTTP 与已有 Gson。 */
public class BilibiliApi {
    private static final Set<String> SHORT_HOSTS = Set.of("b23.tv", "bili2233.cn");
    private static final Pattern SHORT_LINK = Pattern.compile(
            "(?i:https?)://(?i:(b23\\.tv|bili2233\\.cn))/([A-Za-z0-9]{1,64})(?![A-Za-z0-9])");
    private static final Pattern DIRECT_VIDEO_LINK = Pattern.compile(
            "(?i:https?)://(?i:(?:www\\.|m\\.)?bilibili\\.com)/(?:s/)?video/(BV[A-Za-z0-9]{10}|av[1-9][0-9]{0,18})(?![A-Za-z0-9])(?:[/?#][^\\s<>()\"'\\]】），。！？]*)?");
    private static final Pattern DIRECT_BANGUMI_LINK = Pattern.compile(
            "(?i:https?)://(?i:(?:www\\.|m\\.)?bilibili\\.com)/bangumi/play/((?i:ep|ss)[1-9][0-9]{0,18})(?![0-9])(?:[/?#][^\\s<>()\"'\\]】），。！？]*)?");
    private static final Pattern PROFILE_LINK = Pattern.compile(
            "(?i:https?)://(?i:space\\.bilibili\\.com)/([1-9][0-9]{0,18})(?![0-9])");
    private static final Pattern DYNAMIC_ID = Pattern.compile("[1-9][0-9]{0,31}");
    private static final Pattern VIDEO_PATH = Pattern.compile("^/(?:s/)?video/(BV[A-Za-z0-9]{10}|av[1-9][0-9]{0,18})(?:/|$)");
    private static final Pattern BANGUMI_PATH = Pattern.compile("^/bangumi/play/(ep[1-9][0-9]{0,18}|ss[1-9][0-9]{0,18})(?:/|$)", Pattern.CASE_INSENSITIVE);
    private static final Set<String> VIDEO_HOSTS = Set.of("www.bilibili.com", "m.bilibili.com", "bilibili.com");
    private static final String API_BASE = "https://api.bilibili.com/x/web-interface/wbi/view";
    private static final String PGC_SEASON_API = "https://api.bilibili.com/pgc/view/web/season";
    private static final String PGC_EP_INFO_API = "https://api.bilibili.com/pgc/season/episode/web/info";
    private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
            + "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/136.0.0.0 Safari/537.36";
    private static final String SEC_CH_UA = "\"Chromium\";v=\"136\", \"Google Chrome\";v=\"136\", \"Not.A/Brand\";v=\"99\"";
    private static final int[] MIXIN_KEY_ENC_TAB = {
            46, 47, 18, 2, 53, 8, 23, 32, 15, 50, 10, 31, 58, 3, 45, 35,
            27, 43, 5, 49, 33, 9, 42, 19, 29, 28, 14, 39, 12, 38, 41, 13,
            37, 48, 7, 16, 24, 55, 40, 61, 26, 17, 0, 1, 60, 51, 30, 4,
            22, 25, 54, 21, 56, 59, 6, 63, 57, 62, 11, 36, 20, 34, 44, 52
    };
    private static final long BUVID_TTL_NANOS = TimeUnit.HOURS.toNanos(6);
    private static final long WBI_TTL_NANOS = TimeUnit.MINUTES.toNanos(30);

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
    private final Object authLock = new Object();
    private String cachedCookie = "";
    private long cookieExpiresAt;
    private String cachedMixinKey = "";
    private long mixinExpiresAt;

    /** 判断文本中是否包含可解析的 B 站视频或番剧链接（短链或直链）。 */
    public static boolean containsVideoLink(String content) {
        return findFirstLink(content) != null;
    }

    /** 判断文本中是否包含 B 站个人主页链接。 */
    public static boolean containsProfileLink(String content) {
        return content != null && PROFILE_LINK.matcher(content).find();
    }

    /** 一条消息含多个视频/番剧链接时读取第一个；分享追踪参数不传递到接口。 */
    public BilibiliVideo parse(String content) throws IOException, InterruptedException {
        ParsedLink link = findFirstLink(content);
        if (link == null) throw new IOException("未找到有效的 B 站视频或番剧链接");
        ResolvedTarget target = link.kind == TargetKind.SHORT_URL
                ? resolveShortLink(URI.create(link.value))
                : new ResolvedTarget(link.kind, link.value, link.page);
        if (target.kind == TargetKind.BANGUMI) {
            return parseBangumi(target.id);
        }
        return parseStandardVideo(target.id, target.page);
    }

    private BilibiliVideo parseStandardVideo(String videoId, int page) throws IOException, InterruptedException {
        String parameter = videoId.startsWith("BV") ? "bvid=" + videoId : "aid=" + videoId.substring(2);
        Map<String, String> params = new LinkedHashMap<>();
        if (videoId.startsWith("BV")) {
            params.put("bvid", videoId);
        } else {
            params.put("aid", videoId.substring(2));
        }
        JsonObject data = getWbiData(API_BASE, params, "视频");

        String title;
        URI cover;
        String uploaderName;
        long uploaderId;
        JsonObject statistics;
        try {
            JsonObject owner = data.getAsJsonObject("owner");
            title = requiredString(data, "title");
            cover = imageUri(requiredString(data, "pic"));
            uploaderName = requiredString(owner, "name");
            uploaderId = count(owner, "mid");
            if (uploaderId <= 0) throw new IllegalArgumentException("invalid uploader");
            statistics = object(data, "stat") != null ? object(data, "stat") : new JsonObject();
        } catch (RuntimeException e) {
            throw new IOException("B 站返回的视频信息不完整，请稍后重试", e);
        }

        int[] size = coverSize(cover);
        String playerUrl = "https://player.bilibili.com/player.html?" + parameter + "&autoplay=1"
                + (page > 1 ? "&p=" + page : "");
        return new BilibiliVideo(title, cover.toASCIIString(), size[0], size[1], uploaderName, uploaderId,
                count(statistics, "like"), count(statistics, "reply"),
                count(statistics, "favorite"), count(statistics, "share"), playerUrl);
    }

    private BilibiliVideo parseBangumi(String bangumiId) throws IOException, InterruptedException {
        boolean isEpisode = bangumiId.startsWith("ep");
        String numericId = bangumiId.substring(2);
        String url = PGC_SEASON_API + "?" + (isEpisode ? "ep_id=" : "season_id=") + numericId;
        JsonObject result = getPayload(url, "番剧", "result");

        JsonObject episode = isEpisode
                ? findEpisodeById(result, numericId)
                : pickSeasonEpisode(result);
        String resolvedSeasonId = !isEpisode ? numericId : firstPositiveId(result, "season_id");
        String resolvedEpId = isEpisode
                ? numericId
                : firstPositiveId(episode, "ep_id", "id");

        JsonObject epInfo = null;
        if (resolvedEpId != null) {
            try {
                epInfo = getPayload(PGC_EP_INFO_API + "?ep_id=" + resolvedEpId, "分集", "data");
            } catch (IOException ignored) {
                // 分集详情不可用时自动回退到剧集总统计与基础资料
            }
        }

        return buildBangumiVideo(bangumiId, resolvedEpId, resolvedSeasonId, result, episode, epInfo);
    }

    private BilibiliVideo buildBangumiVideo(String bangumiId, String resolvedEpId, String resolvedSeasonId,
                                            JsonObject result, JsonObject episode, JsonObject epInfo)
            throws IOException, InterruptedException {
        String title;
        URI cover;
        String uploaderName;
        long uploaderId;
        JsonObject epStat = object(epInfo, "stat");
        JsonObject seasonStat = object(result, "stat");
        try {
            title = resolveBangumiTitle(result, episode);
            if (title.isBlank()) throw new IllegalArgumentException("missing title");

            String coverRaw = firstNonBlank(
                    optionalString(episode, "cover"),
                    optionalString(result, "horizontal_cover_169"),
                    optionalString(result, "cover"));
            if (coverRaw.isEmpty()) throw new IllegalArgumentException("missing cover");
            cover = imageUri(coverRaw);

            JsonObject upInfo = object(result, "up_info");
            long mid = count(upInfo, "mid");
            String uname = optionalString(upInfo, "uname");
            if (mid <= 0 || uname.isEmpty()) {
                JsonObject relUp = firstObject(epInfo, "related_up");
                mid = count(relUp, "mid");
                uname = optionalString(relUp, "uname");
            }
            if (mid > 0 && !uname.isEmpty()) {
                uploaderId = mid;
                uploaderName = uname;
            } else {
                uploaderId = 0;
                uploaderName = fallbackBangumiSource((int) count(result, "type"));
            }
        } catch (RuntimeException e) {
            throw new IOException("B 站返回的番剧信息不完整，请稍后重试", e);
        }

        long likes = firstCount(epStat, "like");
        if (likes < 0) likes = firstCount(seasonStat, "likes", "like");
        long comments = firstCount(epStat, "reply");
        if (comments < 0) comments = firstCount(seasonStat, "reply");
        long favorites = firstCount(epStat, "favorite");
        if (favorites < 0) favorites = firstCount(seasonStat, "favorite", "favorites");
        long shares = firstCount(epStat, "share");
        if (shares < 0) shares = firstCount(seasonStat, "share");

        int[] size = coverSize(cover);
        String playerUrl = bangumiPlayerUrl(bangumiId, resolvedEpId, resolvedSeasonId);
        return new BilibiliVideo(title, cover.toASCIIString(), size[0], size[1], uploaderName, uploaderId,
                likes, comments, favorites, shares, playerUrl);
    }

    static String bangumiPlayerUrl(String bangumiId, String epId, String seasonId) {
        if (epId != null && !epId.isBlank()) {
            return "https://player.bilibili.com/player.html?episodeId=" + epId
                    + (seasonId != null && !seasonId.isBlank() ? "&seasonId=" + seasonId : "")
                    + "&autoplay=1";
        }
        if (seasonId != null && !seasonId.isBlank()) {
            return "https://player.bilibili.com/player.html?seasonId=" + seasonId + "&autoplay=1";
        }
        return "https://www.bilibili.com/bangumi/play/" + bangumiId;
    }

    /** 主页数值读取 card 接口；archive_count 是投稿视频数，不使用专栏数 article_count。 */
    public BilibiliProfile parseProfile(String content) throws IOException, InterruptedException {
        Matcher link = PROFILE_LINK.matcher(content);
        if (!link.find()) throw new IOException("未找到有效的 B 站主页链接");
        long uid;
        try {
            uid = Long.parseLong(link.group(1));
        } catch (NumberFormatException e) {
            throw new IOException("B 站主页 UID 无效", e);
        }
        JsonObject data = getData("https://api.bilibili.com/x/web-interface/card?mid=" + uid, "主页");
        String name;
        URI avatar;
        long followers;
        long videos;
        try {
            JsonObject card = data.getAsJsonObject("card");
            name = requiredString(card, "name");
            avatar = imageUri(requiredString(card, "face"));
            followers = count(data, "follower");
            if (followers < 0) followers = count(card, "fans");
            videos = count(data, "archive_count");
        } catch (RuntimeException e) {
            throw new IOException("B 站返回的主页信息不完整，请稍后重试", e);
        }

        String latestDynamicUrl = null;
        String dynamicError = null;
        try {
            latestDynamicUrl = latestDynamicUrl(uid);
        } catch (IOException e) {
            dynamicError = e.getMessage();
            System.err.println("[Bilibili] 获取最新动态失败: " + dynamicError);
        }
        return new BilibiliProfile(uid, name, avatar.toASCIIString(), followers, videos,
                latestDynamicUrl, dynamicError);
    }

    /** 比较发布时间，避免空间列表首项是置顶旧动态；时间缺失时按动态编号比较。 */
    private String latestDynamicUrl(long uid) throws IOException, InterruptedException {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("host_mid", Long.toString(uid));
        params.put("features", "itemOpusStyle");
        JsonObject data = getWbiData("https://api.bilibili.com/x/polymer/web-dynamic/v1/feed/space", params, "动态");
        if (!data.has("items") || !data.get("items").isJsonArray()) {
            throw new IOException("B 站返回的动态信息不完整，请稍后重试");
        }
        JsonArray items = data.getAsJsonArray("items");
        if (items.size() == 0) return null;
        BigInteger latestId = null;
        long latestTimestamp = -1;
        for (JsonElement element : items) {
            if (!element.isJsonObject()) continue;
            JsonObject item = element.getAsJsonObject();
            JsonElement idElement = item.get("id_str");
            if (idElement == null || !idElement.isJsonPrimitive()) continue;
            String id = idElement.getAsString();
            if (!DYNAMIC_ID.matcher(id).matches()) continue;
            BigInteger candidateId = new BigInteger(id);
            JsonObject modules = object(item, "modules");
            long timestamp = count(object(modules, "module_author"), "pub_ts");
            boolean newer = latestId == null;
            if (latestId != null) {
                if (timestamp >= 0 && latestTimestamp >= 0 && timestamp != latestTimestamp) {
                    newer = timestamp > latestTimestamp;
                } else {
                    newer = candidateId.compareTo(latestId) > 0;
                }
            }
            if (newer) {
                latestId = candidateId;
                latestTimestamp = timestamp;
            }
        }
        if (latestId == null) throw new IOException("B 站动态列表中没有可识别的动态链接");
        return "https://t.bilibili.com/" + latestId;
    }

    private JsonObject getWbiData(String endpoint, Map<String, String> params, String kind)
            throws IOException, InterruptedException {
        String mixin = ensureMixinKey();
        String query = !mixin.isEmpty()
                ? signWbiParams(params, mixin, Instant.now().getEpochSecond())
                : encodeRawParams(params);
        try {
            return getData(endpoint + "?" + query, kind);
        } catch (IOException e) {
            if (e.getMessage() != null && e.getMessage().contains("限制")) {
                invalidateAuthCache();
            }
            throw e;
        }
    }

    private JsonObject getData(String url, String kind) throws IOException, InterruptedException {
        return getPayload(url, kind, "data");
    }

    private JsonObject getPayload(String url, String kind, String payloadKey) throws IOException, InterruptedException {
        String cookie = ensureAnonymousCookie();
        HttpResponse<String> response = send(apiRequest(URI.create(url), 8, cookie),
                limitedBody(HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8), 1024 * 1024));
        if (response.statusCode() == 412 || response.statusCode() == 403 || response.statusCode() == 429) {
            invalidateAuthCache();
        }
        requireSuccess(response.statusCode());
        try {
            JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
            if (!json.has("code")) throw new IllegalArgumentException("missing code");
            int code = json.get("code").getAsInt();
            if (code != 0) {
                System.err.println("[Bilibili] " + kind + "接口 code=" + code);
                throw new IOException(apiError(code, kind));
            }
            JsonObject payload = object(json, payloadKey);
            if (payload == null) throw new IllegalArgumentException("missing " + payloadKey);
            return payload;
        } catch (RuntimeException e) {
            throw new IOException("B 站返回的" + kind + "信息不完整，请稍后重试", e);
        }
    }

    enum TargetKind { SHORT_URL, VIDEO, BANGUMI }

    static final class ParsedLink {
        final TargetKind kind;
        final String value;
        final int page;

        ParsedLink(TargetKind kind, String value, int page) {
            this.kind = kind;
            this.value = value;
            this.page = page;
        }
    }

    static ParsedLink findFirstLink(String content) {
        if (content == null || content.isEmpty()) return null;
        ParsedLink best = null;
        int bestPos = Integer.MAX_VALUE;

        Matcher shortM = SHORT_LINK.matcher(content);
        if (shortM.find() && shortM.start() < bestPos) {
            bestPos = shortM.start();
            String host = shortM.group(1).toLowerCase(Locale.ROOT);
            best = new ParsedLink(TargetKind.SHORT_URL, "https://" + host + "/" + shortM.group(2), 1);
        }
        Matcher videoM = DIRECT_VIDEO_LINK.matcher(content);
        if (videoM.find() && videoM.start() < bestPos) {
            bestPos = videoM.start();
            int page = 1;
            try {
                page = pageNumberFromUrlString(videoM.group(0));
            } catch (IOException ignored) {
                page = 1;
            }
            best = new ParsedLink(TargetKind.VIDEO, videoM.group(1), page);
        }
        Matcher bangumiM = DIRECT_BANGUMI_LINK.matcher(content);
        if (bangumiM.find() && bangumiM.start() < bestPos) {
            best = new ParsedLink(TargetKind.BANGUMI, bangumiM.group(1).toLowerCase(Locale.ROOT), 1);
        }
        return best;
    }

    /** 手动跟随短链跳转，只允许 B 站域名；一旦取得视频或番剧编号就停止请求网页。 */
    private ResolvedTarget resolveShortLink(URI uri) throws IOException, InterruptedException {
        for (int hop = 0; hop <= 3; hop++) {
            if (!trustedVideoUri(uri)) throw new IOException("该短链接没有指向可解析的 B 站视频");
            if ("http".equalsIgnoreCase(uri.getScheme())) {
                uri = URI.create("https:" + uri.toASCIIString().substring(4));
            }
            String host = uri.getHost().toLowerCase(Locale.ROOT);
            if (VIDEO_HOSTS.contains(host)) {
                Matcher video = VIDEO_PATH.matcher(uri.getPath());
                if (video.find()) return new ResolvedTarget(TargetKind.VIDEO, video.group(1), pageNumber(uri.getRawQuery()));
                Matcher bangumi = BANGUMI_PATH.matcher(uri.getPath());
                if (bangumi.find()) {
                    return new ResolvedTarget(TargetKind.BANGUMI, bangumi.group(1).toLowerCase(Locale.ROOT), 1);
                }
                throw new IOException("该 B 站链接不是视频或番剧，暂不支持解析");
            }
            if (hop == 3) break;
            HttpResponse<Void> response = send(request(uri, 5), HttpResponse.BodyHandlers.discarding());
            int status = response.statusCode();
            if (status == 404 || status == 410) throw new IOException("B 站短链接已失效");
            if (status != 301 && status != 302 && status != 303 && status != 307 && status != 308) {
                requireSuccess(status);
                throw new IOException("B 站短链接已失效或不是视频链接");
            }
            String location = response.headers().firstValue("Location")
                    .orElseThrow(() -> new IOException("B 站短链接未返回视频地址"));
            try {
                uri = uri.resolve(location);
            } catch (IllegalArgumentException e) {
                throw new IOException("B 站短链接返回了无效地址", e);
            }
        }
        throw new IOException("B 站短链接跳转次数过多，暂时无法解析");
    }

    private static int pageNumberFromUrlString(String url) throws IOException {
        int q = url.indexOf('?');
        if (q < 0) return 1;
        int hash = url.indexOf('#', q);
        String rawQuery = hash >= 0 ? url.substring(q + 1, hash) : url.substring(q + 1);
        return pageNumber(rawQuery);
    }

    private static int pageNumber(String rawQuery) throws IOException {
        if (rawQuery == null || rawQuery.isEmpty()) return 1;
        for (String parameter : rawQuery.split("&")) {
            if (!parameter.startsWith("p=")) continue;
            try {
                int page = Integer.parseInt(URLDecoder.decode(parameter.substring(2), StandardCharsets.UTF_8));
                if (page > 0) return page;
            } catch (IllegalArgumentException e) {
                throw new IOException("视频分 P 编号无效", e);
            }
            throw new IOException("视频分 P 编号无效");
        }
        return 1;
    }

    private static final class ResolvedTarget {
        private final TargetKind kind;
        private final String id;
        private final int page;

        private ResolvedTarget(TargetKind kind, String id, int page) {
            this.kind = kind;
            this.id = id;
            this.page = page;
        }
    }

    private static boolean trustedVideoUri(URI uri) {
        String scheme = uri.getScheme();
        if ((!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme)) || uri.getHost() == null
                || uri.getRawUserInfo() != null) {
            return false;
        }
        int port = uri.getPort();
        if (port != -1 && !(("https".equalsIgnoreCase(scheme) && port == 443)
                || ("http".equalsIgnoreCase(scheme) && port == 80))) {
            return false;
        }
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        return SHORT_HOSTS.contains(host) || VIDEO_HOSTS.contains(host);
    }

    /** 封面及头像仅接受 B 站图片 CDN，统一使用 HTTPS。 */
    private static URI imageUri(String value) {
        URI uri = URI.create(value.startsWith("//") ? "https:" + value : value);
        String host = uri.getHost();
        if (host == null || !host.toLowerCase(java.util.Locale.ROOT).endsWith(".hdslb.com")
                || uri.getRawUserInfo() != null || uri.getPort() != -1
                || (!"http".equalsIgnoreCase(uri.getScheme()) && !"https".equalsIgnoreCase(uri.getScheme()))) {
            throw new IllegalArgumentException("invalid image URL");
        }
        return "http".equalsIgnoreCase(uri.getScheme())
                ? URI.create("https:" + uri.toASCIIString().substring(uri.getScheme().length() + 1)) : uri;
    }

    /** QQ 图片需要尺寸：只读图片头中的宽高，不解码像素；获取失败仍可发送封面。 */
    private int[] coverSize(URI cover) throws InterruptedException {
        int[] fallback = {672, 378};
        try {
            HttpResponse<byte[]> response = send(request(cover, 4),
                    limitedBody(HttpResponse.BodyHandlers.ofByteArray(), 4 * 1024 * 1024));
            if (response.statusCode() != 200) return fallback;
            try (MemoryCacheImageInputStream in = new MemoryCacheImageInputStream(
                    new ByteArrayInputStream(response.body()))) {
                Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
                if (!readers.hasNext()) return fallback;
                ImageReader reader = readers.next();
                try {
                    reader.setInput(in, true, true);
                    int width = reader.getWidth(0), height = reader.getHeight(0);
                    return width > 0 && width <= 10_000 && height > 0 && height <= 10_000
                            ? new int[]{width, height} : fallback;
                } finally {
                    reader.dispose();
                }
            }
        } catch (IOException | RuntimeException e) {
            return fallback;
        }
    }

    private static HttpRequest request(URI uri, int timeoutSeconds) {
        return HttpRequest.newBuilder(uri)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8")
                .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
                .header("Referer", "https://www.bilibili.com/")
                .header("Sec-Ch-Ua", SEC_CH_UA)
                .header("Sec-Ch-Ua-Mobile", "?0")
                .header("Sec-Ch-Ua-Platform", "\"Windows\"")
                .timeout(Duration.ofSeconds(timeoutSeconds))
                .GET().build();
    }

    private static HttpRequest apiRequest(URI uri, int timeoutSeconds, String cookie) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json, text/plain, */*")
                .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
                .header("Origin", "https://www.bilibili.com")
                .header("Referer", "https://www.bilibili.com/")
                .header("Sec-Ch-Ua", SEC_CH_UA)
                .header("Sec-Ch-Ua-Mobile", "?0")
                .header("Sec-Ch-Ua-Platform", "\"Windows\"")
                .header("Sec-Fetch-Dest", "empty")
                .header("Sec-Fetch-Mode", "cors")
                .header("Sec-Fetch-Site", "same-site")
                .timeout(Duration.ofSeconds(timeoutSeconds))
                .GET();
        if (cookie != null && !cookie.isEmpty()) {
            builder.header("Cookie", cookie);
        }
        return builder.build();
    }

    /** 通过公开 spi 接口获取匿名 buvid3/buvid4 指纹 Cookie（失败时降级为空，不阻断请求）。 */
    private String ensureAnonymousCookie() throws InterruptedException {
        long now = System.nanoTime();
        synchronized (authLock) {
            if (!cachedCookie.isEmpty() && now < cookieExpiresAt) {
                return cachedCookie;
            }
        }
        try {
            HttpResponse<String> resp = send(
                    apiRequest(URI.create("https://api.bilibili.com/x/frontend/finger/spi"), 5, ""),
                    limitedBody(HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8), 256 * 1024));
            if (resp.statusCode() != 200) return "";
            JsonObject json = JsonParser.parseString(resp.body()).getAsJsonObject();
            JsonObject data = object(json, "data");
            if (data == null) return "";
            String b3 = optionalString(data, "b_3");
            String b4 = optionalString(data, "b_4");
            if (b3.isEmpty()) return "";
            String cookie = b4.isEmpty() ? "buvid3=" + b3 : "buvid3=" + b3 + "; buvid4=" + b4;
            synchronized (authLock) {
                cachedCookie = cookie;
                cookieExpiresAt = System.nanoTime() + BUVID_TTL_NANOS;
            }
            return cookie;
        } catch (IOException | RuntimeException e) {
            return "";
        }
    }

    /** 通过公开 nav 接口拉取 WBI 混排密钥（无需登录）；失败时降级为不签名直连。 */
    private String ensureMixinKey() throws InterruptedException {
        long now = System.nanoTime();
        synchronized (authLock) {
            if (!cachedMixinKey.isEmpty() && now < mixinExpiresAt) {
                return cachedMixinKey;
            }
        }
        try {
            String cookie = ensureAnonymousCookie();
            HttpResponse<String> resp = send(
                    apiRequest(URI.create("https://api.bilibili.com/x/web-interface/nav"), 5, cookie),
                    limitedBody(HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8), 512 * 1024));
            if (resp.statusCode() != 200) return "";
            JsonObject json = JsonParser.parseString(resp.body()).getAsJsonObject();
            JsonObject data = object(json, "data");
            JsonObject wbiImg = object(data, "wbi_img");
            if (wbiImg == null) return "";
            String imgUrl = optionalString(wbiImg, "img_url");
            String subUrl = optionalString(wbiImg, "sub_url");
            String mixin = mixinKey(imgUrl, subUrl);
            if (mixin.isEmpty()) return "";
            synchronized (authLock) {
                cachedMixinKey = mixin;
                mixinExpiresAt = System.nanoTime() + WBI_TTL_NANOS;
            }
            return mixin;
        } catch (IOException | RuntimeException e) {
            return "";
        }
    }

    private void invalidateAuthCache() {
        synchronized (authLock) {
            cachedCookie = "";
            cookieExpiresAt = 0;
            cachedMixinKey = "";
            mixinExpiresAt = 0;
        }
    }

    static String mixinKey(String imgUrl, String subUrl) {
        String imgKey = extractWbiKey(imgUrl);
        String subKey = extractWbiKey(subUrl);
        String raw = imgKey + subKey;
        if (raw.length() < 64) return "";
        StringBuilder out = new StringBuilder(32);
        for (int i = 0; i < 32; i++) {
            out.append(raw.charAt(MIXIN_KEY_ENC_TAB[i]));
        }
        return out.toString();
    }

    private static String extractWbiKey(String url) {
        if (url == null || url.isBlank()) return "";
        int slash = url.lastIndexOf('/');
        String file = slash >= 0 ? url.substring(slash + 1) : url;
        int dot = file.indexOf('.');
        return dot >= 0 ? file.substring(0, dot) : file;
    }

    static String signWbiParams(Map<String, String> params, String mixinKey, long wts) {
        TreeMap<String, String> sorted = new TreeMap<>(params);
        sorted.put("wts", Long.toString(wts));
        StringBuilder query = new StringBuilder();
        for (Map.Entry<String, String> entry : sorted.entrySet()) {
            if (query.length() > 0) query.append('&');
            String cleanValue = entry.getValue() == null ? "" : entry.getValue().replaceAll("[!'()*]", "");
            query.append(urlEncode(entry.getKey())).append('=').append(urlEncode(cleanValue));
        }
        String wRid = md5Hex(query + mixinKey);
        return query + "&w_rid=" + wRid;
    }

    private static String encodeRawParams(Map<String, String> params) {
        StringBuilder query = new StringBuilder();
        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (query.length() > 0) query.append('&');
            query.append(urlEncode(entry.getKey())).append('=').append(urlEncode(entry.getValue()));
        }
        return query.toString();
    }

    private static String urlEncode(String s) {
        return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static String md5Hex(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("MD5").digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(32);
            for (byte b : digest) {
                hex.append(Character.forDigit((b >>> 4) & 0xF, 16));
                hex.append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String optionalString(JsonObject object, String key) {
        if (object == null || !object.has(key) || object.get(key).isJsonNull()) return "";
        JsonElement el = object.get(key);
        return el.isJsonPrimitive() ? el.getAsString() : "";
    }

    private <T> HttpResponse<T> send(HttpRequest request, HttpResponse.BodyHandler<T> handler)
            throws IOException, InterruptedException {
        try {
            HttpResponse<T> response = http.send(request, handler);
            // 不输出查询串或响应正文；GitHub 环境下可从日志判断具体哪个接口被拒绝。
            System.out.println("[Bilibili] " + request.uri().getHost() + request.uri().getPath()
                    + " -> HTTP " + response.statusCode());
            return response;
        } catch (HttpTimeoutException e) {
            throw new IOException("B 站请求超时，请稍后重试", e);
        } catch (IOException e) {
            throw new IOException("B 站请求失败，请稍后重试", e);
        }
    }

    /** 在接收阶段限制响应大小，超限立即取消，避免整个响应已读入内存后才检查。 */
    private static <T> HttpResponse.BodyHandler<T> limitedBody(HttpResponse.BodyHandler<T> handler, int maxBytes) {
        return info -> {
            HttpResponse.BodySubscriber<T> delegate = handler.apply(info);
            return new HttpResponse.BodySubscriber<T>() {
                private Flow.Subscription subscription;
                private long received;
                private boolean done;

                @Override
                public CompletionStage<T> getBody() { return delegate.getBody(); }

                @Override
                public void onSubscribe(Flow.Subscription value) {
                    subscription = value;
                    delegate.onSubscribe(value);
                }

                @Override
                public void onNext(List<ByteBuffer> buffers) {
                    if (done) return;
                    for (ByteBuffer buffer : buffers) received += buffer.remaining();
                    if (received > maxBytes) {
                        subscription.cancel();
                        onError(new IOException("B 站响应内容过大"));
                    } else {
                        delegate.onNext(buffers);
                    }
                }

                @Override
                public void onError(Throwable error) {
                    if (done) return;
                    done = true;
                    delegate.onError(error);
                }

                @Override
                public void onComplete() {
                    if (done) return;
                    done = true;
                    delegate.onComplete();
                }
            };
        };
    }

    private static void requireSuccess(int status) throws IOException {
        if (status == 412 || status == 429 || status == 403) {
            throw new IOException("B 站暂时限制了请求，请稍后重试");
        }
        if (status != 200) throw new IOException("B 站接口暂时不可用，请稍后重试");
    }

    private static String apiError(int code, String kind) {
        switch (code) {
            case -404: case 62002: return kind + "不存在或不可见，无法解析";
            case -101: case -403: case 62012: return "该" + kind + "需要登录或没有访问权限，无法解析";
            case 62004: return "视频正在审核中，暂时无法解析";
            case -352: case -412: return "B 站暂时限制了请求，请稍后重试";
            default: return "B 站" + kind + "信息获取失败，请稍后重试";
        }
    }

    private static JsonObject findEpisodeById(JsonObject result, String epIdText) {
        long targetId;
        try {
            targetId = Long.parseLong(epIdText);
        } catch (NumberFormatException e) {
            return null;
        }
        JsonObject found = matchEpisodeInArray(array(result, "episodes"), targetId);
        if (found != null) return found;
        JsonArray sections = array(result, "section");
        if (sections != null) {
            for (JsonElement secEl : sections) {
                if (!secEl.isJsonObject()) continue;
                found = matchEpisodeInArray(array(secEl.getAsJsonObject(), "episodes"), targetId);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static JsonObject pickSeasonEpisode(JsonObject result) {
        JsonArray episodes = array(result, "episodes");
        if (episodes == null || episodes.size() == 0) return null;
        long newEpId = count(object(result, "new_ep"), "id");
        if (newEpId > 0) {
            JsonObject match = matchEpisodeInArray(episodes, newEpId);
            if (match != null) return match;
        }
        JsonElement first = episodes.get(0);
        return first != null && first.isJsonObject() ? first.getAsJsonObject() : null;
    }

    private static JsonObject matchEpisodeInArray(JsonArray episodes, long epId) {
        if (episodes == null) return null;
        for (JsonElement el : episodes) {
            if (!el.isJsonObject()) continue;
            JsonObject ep = el.getAsJsonObject();
            if (count(ep, "ep_id") == epId || count(ep, "id") == epId) {
                return ep;
            }
        }
        return null;
    }

    private static String resolveBangumiTitle(JsonObject result, JsonObject episode) {
        String seasonTitle = firstNonBlank(optionalString(result, "season_title"), optionalString(result, "title"));
        if (episode != null) {
            String shareCopy = optionalString(episode, "share_copy");
            if (!shareCopy.isEmpty()) return shareCopy;
            String showTitle = firstNonBlank(optionalString(episode, "show_title"), optionalString(episode, "long_title"),
                    optionalString(episode, "title"));
            if (!seasonTitle.isEmpty() && !showTitle.isEmpty()) {
                return "《" + seasonTitle + "》 " + showTitle;
            }
            if (!showTitle.isEmpty()) return showTitle;
        }
        return firstNonBlank(optionalString(result, "share_copy"), seasonTitle);
    }

    static String fallbackBangumiSource(int type) {
        return switch (type) {
            case 1 -> "哔哩哔哩番剧";
            case 2 -> "哔哩哔哩电影";
            case 3 -> "哔哩哔哩纪录片";
            case 4 -> "哔哩哔哩国创";
            case 5 -> "哔哩哔哩电视剧";
            case 7 -> "哔哩哔哩综艺";
            default -> "哔哩哔哩正版";
        };
    }

    private static String firstPositiveId(JsonObject obj, String... keys) {
        for (String key : keys) {
            long val = count(obj, key);
            if (val > 0) return Long.toString(val);
        }
        return null;
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) return value.trim();
        }
        return "";
    }

    private static long firstCount(JsonObject object, String... keys) {
        for (String key : keys) {
            long v = count(object, key);
            if (v >= 0) return v;
        }
        return -1;
    }

    private static JsonArray array(JsonObject parent, String key) {
        JsonElement value = parent == null ? null : parent.get(key);
        return value != null && value.isJsonArray() ? value.getAsJsonArray() : null;
    }

    private static JsonObject firstObject(JsonObject parent, String key) {
        JsonArray arr = array(parent, key);
        if (arr == null || arr.size() == 0) return null;
        JsonElement first = arr.get(0);
        return first != null && first.isJsonObject() ? first.getAsJsonObject() : null;
    }

    private static JsonObject object(JsonObject parent, String key) {
        JsonElement value = parent == null ? null : parent.get(key);
        return value != null && value.isJsonObject() ? value.getAsJsonObject() : null;
    }

    private static String requiredString(JsonObject object, String key) {
        if (object == null || !object.has(key) || object.get(key).isJsonNull()
                || !object.get(key).isJsonPrimitive() || !object.get(key).getAsJsonPrimitive().isString()) {
            throw new IllegalArgumentException("missing " + key);
        }
        String value = object.get(key).getAsString();
        if (value.isBlank()) throw new IllegalArgumentException("empty " + key);
        return value;
    }

    private static long count(JsonObject object, String key) {
        JsonElement value = object == null ? null : object.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) return -1;
        try {
            long count = value.getAsBigDecimal().longValueExact();
            return count >= 0 ? count : -1;
        } catch (ArithmeticException | NumberFormatException e) {
            return -1;
        }
    }
}
