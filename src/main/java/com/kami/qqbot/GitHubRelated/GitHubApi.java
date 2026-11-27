package com.kami.qqbot.GitHubRelated;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.kami.qqbot.GitHubRelated.GitHubRepo.ActionStatus;
import com.kami.qqbot.GitHubRelated.GitHubRepo.Contributor;
import com.kami.qqbot.GitHubRelated.GitHubRepo.LatestCommit;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** GitHub REST API 客户端，拉取仓库信息、贡献者头像、最近提交与 Actions 状态。 */
public class GitHubApi {

    public static final class RepoRef {
        private final String owner;
        private final String repo;
        private final boolean profileTarget;

        public RepoRef(String owner, String repo) {
            this(owner, repo, false);
        }

        public RepoRef(String owner, String repo, boolean profileTarget) {
            this.owner = owner;
            this.repo = repo;
            this.profileTarget = profileTarget;
        }

        public String owner() { return owner; }
        public String repo() { return repo; }
        public boolean profileTarget() { return profileTarget; }
        public String fullName() { return owner + "/" + repo; }
    }

    public static final class FetchResult {
        private final GitHubRepo repo;
        private final Map<String, BufferedImage> avatars;
        private final Map<String, ReadmeMedia> media;

        public FetchResult(GitHubRepo repo, Map<String, BufferedImage> avatars) {
            this(repo, avatars, Map.of());
        }

        public FetchResult(GitHubRepo repo, Map<String, BufferedImage> avatars, Map<String, ReadmeMedia> media) {
            this.repo = repo;
            this.avatars = avatars;
            this.media = media;
        }

        public GitHubRepo repo() { return repo; }
        public Map<String, BufferedImage> avatars() { return avatars; }
        public Map<String, ReadmeMedia> media() { return media; }
    }

    private static final Pattern REPO_URL = Pattern.compile(
            "https?://(?:www\\.)?github\\.com/([A-Za-z0-9](?:[A-Za-z0-9-]{0,38}))(?:/([^\\s/?#]+))?(?:[/?#][^\\s]*)?",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern REPO_NAME = Pattern.compile("^[A-Za-z0-9._-]{1,100}$");
    private static final Set<String> RESERVED_OWNERS = Set.of(
            "about", "account", "apps", "blog", "codespaces", "collections", "contact",
            "copilot", "customer-stories", "dashboard", "discussions", "enterprise",
            "events", "explore", "features", "gist", "issues", "login", "logout",
            "marketplace", "new", "notifications", "orgs", "organizations", "pricing",
            "pulls", "readme", "search", "security", "sessions", "settings",
            "signup", "site", "sponsors", "stars", "team", "topics", "trending",
            "users", "watching"
    );
    private static final Set<String> RUNNING_STATUSES = Set.of("queued", "in_progress", "waiting", "pending", "requested");
    private static final Set<String> FAILED_CONCLUSIONS = Set.of("failure", "timed_out", "action_required", "startup_failure");

    private static final int MAX_JSON_BYTES = 2 * 1024 * 1024;
    private static final int MAX_AVATAR_BYTES = 1024 * 1024;
    private static final int MAX_README_MEDIA_BYTES = 20 * 1024 * 1024;
    private static final int MAX_README_MEDIA_COUNT = 24;
    private static final long CACHE_TTL_NANOS = TimeUnit.SECONDS.toNanos(20);
    private static final int MAX_CACHE_ENTRIES = 32;

    private final String token;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(6))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    private final Map<String, CachedFetch> cache = new LinkedHashMap<>();

    public GitHubApi(String token) {
        this.token = token == null ? "" : token.trim();
    }

    /**
     * 从文本中提取第一个合法的 GitHub 仓库或用户主页链接。
     * 用户主页链接（https://github.com/owner）会映射到特殊仓库 owner/owner。
     */
    public static RepoRef extractRepoRef(String content) {
        if (content == null || content.isBlank()) return null;
        Matcher m = REPO_URL.matcher(content);
        while (m.find()) {
            String owner = trimTrailingPunctuation(m.group(1));
            if (owner.isEmpty() || RESERVED_OWNERS.contains(owner.toLowerCase(Locale.ROOT))) continue;
            String group2 = m.group(2);
            if (group2 == null) {
                return new RepoRef(owner, owner, true);
            }
            String rawRepo = trimTrailingPunctuation(group2);
            if (rawRepo.endsWith(".git")) {
                rawRepo = rawRepo.substring(0, rawRepo.length() - 4);
            }
            if (rawRepo.isEmpty() || ".".equals(rawRepo) || "..".equals(rawRepo)) continue;
            if (!REPO_NAME.matcher(rawRepo).matches()) continue;
            return new RepoRef(owner, rawRepo, owner.equalsIgnoreCase(rawRepo));
        }
        return null;
    }

    private static String trimTrailingPunctuation(String s) {
        int end = s.length();
        while (end > 0) {
            char ch = s.charAt(end - 1);
            if (ch == ')' || ch == ']' || ch == '>' || ch == ',' || ch == ';'
                    || ch == '!' || ch == '\'' || ch == '"' || ch == '。' || ch == '，' || ch == '）') {
                end--;
            } else {
                break;
            }
        }
        return s.substring(0, end);
    }

    public FetchResult fetch(String content) throws IOException, InterruptedException {
        RepoRef ref = extractRepoRef(content);
        if (ref == null) throw new IOException("未找到有效的 GitHub 仓库链接");
        return fetch(ref);
    }

    public FetchResult fetch(RepoRef ref) throws IOException, InterruptedException {
        String cacheKey = ref.fullName().toLowerCase(Locale.ROOT);
        long now = System.nanoTime();
        synchronized (cache) {
            CachedFetch cached = cache.get(cacheKey);
            if (cached != null && now < cached.expiresAt) {
                return cached.result;
            }
        }

        String base = "https://api.github.com/repos/"
                + encodeSegment(ref.owner()) + "/" + encodeSegment(ref.repo());
        JsonObject repoJson = fetchRepoJsonOrNullIfMissingSpecial(base, ref);
        if (repoJson == null) {
            GitHubRepo missingRepo = fetchMissingSpecialRepo(ref.owner());
            Map<String, BufferedImage> avatars = fetchAvatars(missingRepo);
            FetchResult result = new FetchResult(missingRepo, avatars);
            cacheResult(cacheKey, result);
            return result;
        }

        // 并行获取贡献者、最近一次提交、Actions 工作流状态与 README
        CompletableFuture<ContributorsPart> contribFuture = CompletableFuture.supplyAsync(() -> fetchContributors(base));
        CompletableFuture<LatestCommit> commitFuture = CompletableFuture.supplyAsync(() -> fetchLatestCommit(base));
        CompletableFuture<JsonObject> runsFuture = CompletableFuture.supplyAsync(() -> fetchActionsRuns(base));
        CompletableFuture<String> readmeFuture = CompletableFuture.supplyAsync(() -> fetchReadme(base));

        ContributorsPart contrib = joinQuietly(contribFuture, new ContributorsPart(List.of(), false));
        LatestCommit commit = joinQuietly(commitFuture, null);
        JsonObject runsJson = joinQuietly(runsFuture, null);
        String readmeText = joinQuietly(readmeFuture, null);

        ActionStatus actionStatus = resolveActionStatus(runsJson, commit != null ? commit.sha() : null);

        String name = str(repoJson, "name", ref.repo());
        String fullName = str(repoJson, "full_name", ref.fullName());
        String htmlUrl = str(repoJson, "html_url", "https://github.com/" + fullName);
        JsonObject ownerObj = obj(repoJson, "owner");
        String ownerLogin = str(ownerObj, "login", ref.owner());
        String ownerAvatarUrl = str(ownerObj, "avatar_url", null);
        String ownerType = str(ownerObj, "type", "User");
        String description = str(repoJson, "description", null);
        long stars = lng(repoJson, "stargazers_count", 0);
        long openIssues = lng(repoJson, "open_issues_count", 0);
        boolean hasIssues = bool(repoJson, "has_issues", true);
        long forks = lng(repoJson, "forks_count", 0);
        String language = str(repoJson, "language", null);
        String license = resolveLicense(obj(repoJson, "license"));
        String defaultBranch = str(repoJson, "default_branch", "main");
        boolean fork = bool(repoJson, "fork", false);
        JsonObject parentObj = obj(repoJson, "parent");
        String parentFullName = parentObj != null ? str(parentObj, "full_name", null) : null;
        boolean archived = bool(repoJson, "archived", false);
        boolean template = bool(repoJson, "is_template", false);
        long sizeKb = lng(repoJson, "size", 0);
        boolean empty = commit == null && sizeKb == 0;

        GitHubRepo repo = new GitHubRepo(
                name, fullName, htmlUrl,
                ownerLogin, ownerAvatarUrl, ownerType,
                description, stars, openIssues, hasIssues, forks,
                language, license, defaultBranch, fork, parentFullName,
                archived, template, empty, false,
                contrib.truncated, contrib.items,
                commit, actionStatus, readmeText
        );

        CompletableFuture<Map<String, BufferedImage>> avatarsFuture =
                CompletableFuture.supplyAsync(() -> fetchAvatars(repo));
        CompletableFuture<Map<String, ReadmeMedia>> mediaFuture =
                CompletableFuture.supplyAsync(() -> fetchReadmeMedia(repo));

        Map<String, BufferedImage> avatars = joinQuietly(avatarsFuture, Collections.emptyMap());
        Map<String, ReadmeMedia> media = joinQuietly(mediaFuture, Collections.emptyMap(), 24);
        FetchResult result = new FetchResult(repo, avatars, media);
        cacheResult(cacheKey, result);
        return result;
    }

    private void cacheResult(String cacheKey, FetchResult result) {
        synchronized (cache) {
            cache.put(cacheKey, new CachedFetch(result, System.nanoTime() + CACHE_TTL_NANOS));
            if (cache.size() > MAX_CACHE_ENTRIES) {
                cache.remove(cache.keySet().iterator().next());
            }
        }
    }

    private JsonObject fetchRepoJsonOrNullIfMissingSpecial(String base, RepoRef ref)
            throws IOException, InterruptedException {
        HttpResponse<String> resp = sendApi(base, 8);
        int status = resp.statusCode();
        if (status == 404) {
            if (ref.profileTarget() || ref.owner().equalsIgnoreCase(ref.repo())) {
                return null;
            }
            throw new IOException("未找到该 GitHub 仓库（可能不存在或为私有仓库）");
        }
        checkApiStatus(resp, "仓库");
        return parseJsonObject(resp.body(), "GitHub 返回的仓库数据无效");
    }

    private GitHubRepo fetchMissingSpecialRepo(String owner) throws IOException, InterruptedException {
        HttpResponse<String> resp = sendApi("https://api.github.com/users/" + encodeSegment(owner), 8);
        if (resp.statusCode() == 404) {
            throw new IOException("未找到该 GitHub 用户或仓库");
        }
        checkApiStatus(resp, "用户");
        JsonObject userJson = parseJsonObject(resp.body(), "GitHub 返回的用户数据无效");
        String login = str(userJson, "login", owner);
        String avatarUrl = str(userJson, "avatar_url", null);
        String type = str(userJson, "type", "User");
        String bio = str(userJson, "bio", null);
        return new GitHubRepo(
                login, login + "/" + login, "https://github.com/" + login,
                login, avatarUrl, type, bio,
                0, 0, false, 0,
                null, null, false, null,
                false, false, true, true, false,
                List.of(), null, new ActionStatus(ActionStatus.State.NONE, "无工作流")
        );
    }

    private static void checkApiStatus(HttpResponse<String> resp, String kind) throws IOException {
        int status = resp.statusCode();
        if (status == 451) {
            throw new IOException("该 GitHub " + kind + "因合规原因不可访问");
        }
        if (status == 403 || status == 429) {
            String remaining = resp.headers().firstValue("X-RateLimit-Remaining").orElse("");
            if ("0".equals(remaining) || resp.body().toLowerCase(Locale.ROOT).contains("rate limit")) {
                throw new IOException("GitHub API 达到速率限制，请稍后再试");
            }
            throw new IOException("暂无权限访问该 GitHub " + kind);
        }
        if (status != 200) {
            throw new IOException("GitHub 接口暂时不可用（HTTP " + status + "）");
        }
    }

    private static JsonObject parseJsonObject(String body, String errorMessage) throws IOException {
        try {
            return JsonParser.parseString(body).getAsJsonObject();
        } catch (RuntimeException e) {
            throw new IOException(errorMessage, e);
        }
    }

    /** 根据 Actions runs JSON 与最近 commit SHA 归纳工作流状态。 */
    public static ActionStatus resolveActionStatus(JsonObject runsJson, String latestSha) {
        if (runsJson == null || !runsJson.has("workflow_runs") || !runsJson.get("workflow_runs").isJsonArray()) {
            return new ActionStatus(ActionStatus.State.NONE, "无工作流");
        }
        JsonArray runs = runsJson.getAsJsonArray("workflow_runs");
        if (runs.size() == 0) {
            return new ActionStatus(ActionStatus.State.NONE, "无工作流");
        }

        List<JsonObject> target = new ArrayList<>();
        if (latestSha != null && !latestSha.isBlank()) {
            for (JsonElement el : runs) {
                if (!el.isJsonObject()) continue;
                JsonObject run = el.getAsJsonObject();
                String head = str(run, "head_sha", "");
                if (head.startsWith(latestSha) || latestSha.startsWith(head)) {
                    target.add(run);
                }
            }
        }
        if (target.isEmpty()) {
            JsonElement first = runs.get(0);
            if (first.isJsonObject()) {
                target.add(first.getAsJsonObject());
            }
        }
        if (target.isEmpty()) {
            return new ActionStatus(ActionStatus.State.NONE, "无工作流");
        }

        boolean hasRunning = false;
        boolean hasFailed = false;
        boolean hasPassed = false;
        boolean hasCancelled = false;
        for (JsonObject run : target) {
            String status = str(run, "status", "").toLowerCase(Locale.ROOT);
            String conclusion = str(run, "conclusion", "").toLowerCase(Locale.ROOT);
            if (RUNNING_STATUSES.contains(status)) {
                hasRunning = true;
            } else if (FAILED_CONCLUSIONS.contains(conclusion)) {
                hasFailed = true;
            } else if ("success".equals(conclusion)) {
                hasPassed = true;
            } else if ("cancelled".equals(conclusion)) {
                hasCancelled = true;
            }
        }

        if (hasFailed) return new ActionStatus(ActionStatus.State.FAILED, "Actions 失败");
        if (hasRunning) return new ActionStatus(ActionStatus.State.RUNNING, "Actions 运行中");
        if (hasPassed) return new ActionStatus(ActionStatus.State.PASSED, "Actions 通过");
        if (hasCancelled) return new ActionStatus(ActionStatus.State.CANCELLED, "Actions 已取消");
        return new ActionStatus(ActionStatus.State.NONE, "Actions 已跳过");
    }

    private ContributorsPart fetchContributors(String base) {
        try {
            HttpResponse<String> resp = sendApi(base + "/contributors?per_page=8&anon=false", 6);
            if (resp.statusCode() == 204) return new ContributorsPart(List.of(), false);
            if (resp.statusCode() == 403 || resp.statusCode() == 422) {
                // 超大型仓库（如 linux）GitHub 拒绝列举贡献者，标记 truncated 以回退提示
                return new ContributorsPart(List.of(), true);
            }
            if (resp.statusCode() != 200) return new ContributorsPart(List.of(), false);
            JsonArray arr = JsonParser.parseString(resp.body()).getAsJsonArray();
            List<Contributor> list = new ArrayList<>();
            for (JsonElement el : arr) {
                if (!el.isJsonObject()) continue;
                JsonObject o = el.getAsJsonObject();
                String login = str(o, "login", "");
                String avatar = str(o, "avatar_url", null);
                int contributions = (int) Math.min(Integer.MAX_VALUE, lng(o, "contributions", 0));
                if (!login.isEmpty()) {
                    list.add(new Contributor(login, avatar, contributions));
                }
            }
            boolean hasMoreHeader = resp.headers().firstValue("Link").map(l -> l.contains("rel=\"next\"")).orElse(false);
            return new ContributorsPart(list, hasMoreHeader || list.size() > 5);
        } catch (Exception e) {
            return new ContributorsPart(List.of(), false);
        }
    }

    private LatestCommit fetchLatestCommit(String base) {
        try {
            HttpResponse<String> resp = sendApi(base + "/commits?per_page=1", 6);
            if (resp.statusCode() == 409 || resp.statusCode() == 404 || resp.statusCode() != 200) {
                return null;
            }
            JsonArray arr = JsonParser.parseString(resp.body()).getAsJsonArray();
            if (arr.size() == 0 || !arr.get(0).isJsonObject()) return null;
            JsonObject item = arr.get(0).getAsJsonObject();
            String fullSha = str(item, "sha", "");
            if (fullSha.isEmpty()) return null;
            String shortSha = fullSha.length() > 7 ? fullSha.substring(0, 7) : fullSha;
            JsonObject commitObj = obj(item, "commit");
            String msg = firstLine(str(commitObj, "message", ""));
            JsonObject committer = obj(commitObj, "committer");
            String date = str(committer, "date", null);
            if (date == null) {
                date = str(obj(commitObj, "author"), "date", null);
            }
            return new LatestCommit(shortSha, msg, date);
        } catch (Exception e) {
            return null;
        }
    }

    private JsonObject fetchActionsRuns(String base) {
        try {
            HttpResponse<String> resp = sendApi(base + "/actions/runs?per_page=8", 6);
            if (resp.statusCode() != 200) return null;
            return JsonParser.parseString(resp.body()).getAsJsonObject();
        } catch (Exception e) {
            return null;
        }
    }

    private String fetchReadme(String base) {
        try {
            HttpResponse<String> resp = sendApi(base + "/readme", "application/vnd.github.raw+json", 6, 256 * 1024);
            if (resp.statusCode() != 200) return null;
            String body = resp.body();
            return body == null || body.isBlank() ? null : body;
        } catch (Exception e) {
            return null;
        }
    }

    private Map<String, BufferedImage> fetchAvatars(GitHubRepo repo) {
        List<String> urls = new ArrayList<>();
        if (repo.ownerAvatarUrl() != null) urls.add(repo.ownerAvatarUrl());
        int maxContribAvatars = Math.min(5, repo.contributors().size());
        for (int i = 0; i < maxContribAvatars; i++) {
            String url = repo.contributors().get(i).avatarUrl();
            if (url != null && !urls.contains(url)) urls.add(url);
        }
        if (urls.isEmpty()) return Collections.emptyMap();

        List<CompletableFuture<Map.Entry<String, BufferedImage>>> futures = new ArrayList<>();
        for (String url : urls) {
            futures.add(CompletableFuture.supplyAsync(() -> Map.entry(url, downloadAvatar(url))));
        }
        Map<String, BufferedImage> out = new LinkedHashMap<>();
        for (CompletableFuture<Map.Entry<String, BufferedImage>> f : futures) {
            try {
                Map.Entry<String, BufferedImage> entry = f.get(5, TimeUnit.SECONDS);
                if (entry.getValue() != null) {
                    out.put(entry.getKey(), entry.getValue());
                }
            } catch (Exception ignored) {
            }
        }
        return out;
    }

    private Map<String, ReadmeMedia> fetchReadmeMedia(GitHubRepo repo) {
        if (repo.readmeText() == null || repo.readmeText().isBlank()) return Collections.emptyMap();
        List<String> allUrls = ReadmeMarkdownParser.extractMediaUrls(
                repo.readmeText(), repo.ownerLogin(), repo.name(), repo.defaultBranch());
        if (allUrls.isEmpty()) return Collections.emptyMap();

        record MediaEntry(String url, ReadmeMedia media) {}
        int count = Math.min(MAX_README_MEDIA_COUNT, allUrls.size());
        List<CompletableFuture<MediaEntry>> futures = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            String url = allUrls.get(i);
            futures.add(CompletableFuture.supplyAsync(() -> new MediaEntry(url, downloadReadmeMedia(url))));
        }
        Map<String, ReadmeMedia> out = new LinkedHashMap<>();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(21);
        for (CompletableFuture<MediaEntry> f : futures) {
            long remainingMs = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
            if (remainingMs <= 0) {
                if (f.isDone() && !f.isCompletedExceptionally()) {
                    MediaEntry entry = f.getNow(null);
                    if (entry != null && entry.media() != null) {
                        out.put(entry.url(), entry.media());
                    }
                }
                continue;
            }
            try {
                MediaEntry entry = f.get(remainingMs, TimeUnit.MILLISECONDS);
                if (entry != null && entry.media() != null) {
                    out.put(entry.url(), entry.media());
                }
            } catch (Exception ignored) {
            }
        }
        return out;
    }

    private ReadmeMedia downloadReadmeMedia(String url) {
        try {
            URI uri = URI.create(url);
            if (!trustedReadmeMediaUri(uri)) return null;
            HttpRequest req = HttpRequest.newBuilder(uri)
                    .header("User-Agent", "Kami-QQBot")
                    .header("Accept", "image/svg+xml,image/webp,image/png,image/jpeg,image/*;q=0.8")
                    .timeout(Duration.ofSeconds(18))
                    .GET().build();
            HttpResponse<byte[]> resp = http.send(req, limitedBody(HttpResponse.BodyHandlers.ofByteArray(), MAX_README_MEDIA_BYTES));
            if (resp.statusCode() != 200 || resp.body().length == 0) {
                System.out.println("[GitHub] README 资源 HTTP " + resp.statusCode() + ": " + url);
                return null;
            }
            String contentType = resp.headers().firstValue("Content-Type").orElse("");
            ReadmeMedia media = ReadmeMedia.decode(resp.body(), url, contentType);
            if (media == null) {
                System.out.println("[GitHub] README 资源解码为空: " + url + " (" + contentType + ")");
            }
            return media;
        } catch (Exception e) {
            System.out.println("[GitHub] README 资源下载失败: " + url + " (" + e.getMessage() + ")");
            return null;
        }
    }

    static boolean trustedReadmeMediaUri(URI uri) {
        if (uri == null || !"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                || uri.getRawUserInfo() != null || (uri.getPort() != -1 && uri.getPort() != 443)) {
            return false;
        }
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        if (host.equals("localhost") || host.endsWith(".local") || host.endsWith(".internal")
                || host.startsWith("127.") || host.startsWith("10.") || host.startsWith("192.168.")
                || host.equals("0.0.0.0") || host.equals("::1")) {
            return false;
        }
        return true;
    }

    private BufferedImage downloadAvatar(String rawUrl) {
        try {
            String sized = rawUrl.contains("?") ? rawUrl + "&s=192" : rawUrl + "?s=192";
            URI uri = URI.create(sized);
            if (!trustedAvatarUri(uri)) return null;
            HttpRequest req = HttpRequest.newBuilder(uri)
                    .header("User-Agent", "Kami-QQBot")
                    .timeout(Duration.ofSeconds(4))
                    .GET().build();
            HttpResponse<byte[]> resp = http.send(req, limitedBody(HttpResponse.BodyHandlers.ofByteArray(), MAX_AVATAR_BYTES));
            if (resp.statusCode() != 200 || resp.body().length == 0) return null;
            return ImageIO.read(new ByteArrayInputStream(resp.body()));
        } catch (Exception e) {
            return null;
        }
    }

    static boolean trustedAvatarUri(URI uri) {
        if (uri == null || !"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                || uri.getRawUserInfo() != null || (uri.getPort() != -1 && uri.getPort() != 443)) {
            return false;
        }
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        return host.equals("github.com")
                || host.endsWith(".githubusercontent.com")
                || host.equals("githubusercontent.com");
    }

    private HttpResponse<String> sendApi(String url, int timeoutSeconds) throws IOException, InterruptedException {
        return sendApi(url, "application/vnd.github+json", timeoutSeconds, MAX_JSON_BYTES);
    }

    private HttpResponse<String> sendApi(String url, String accept, int timeoutSeconds, int maxBytes)
            throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .header("Accept", accept)
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", "Kami-QQBot")
                .timeout(Duration.ofSeconds(timeoutSeconds))
                .GET();
        if (!token.isEmpty()) {
            builder.header("Authorization", "Bearer " + token);
        }
        try {
            HttpResponse<String> resp = http.send(builder.build(),
                    limitedBody(HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8), maxBytes));
            URI uri = URI.create(url);
            System.out.println("[GitHub] " + uri.getHost() + uri.getPath() + " -> HTTP " + resp.statusCode());
            return resp;
        } catch (HttpTimeoutException e) {
            throw new IOException("GitHub 请求超时，请稍后重试", e);
        } catch (IOException e) {
            throw new IOException("GitHub 请求失败，请稍后重试", e);
        }
    }

    private static <T> HttpResponse.BodyHandler<T> limitedBody(HttpResponse.BodyHandler<T> handler, int maxBytes) {
        return info -> {
            HttpResponse.BodySubscriber<T> delegate = handler.apply(info);
            return new HttpResponse.BodySubscriber<>() {
                private Flow.Subscription subscription;
                private long received;
                private boolean done;

                @Override public CompletionStage<T> getBody() { return delegate.getBody(); }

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
                        onError(new IOException("GitHub 响应内容过大"));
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

    private static <T> T joinQuietly(CompletableFuture<T> future, T fallback) {
        return joinQuietly(future, fallback, 9);
    }

    private static <T> T joinQuietly(CompletableFuture<T> future, T fallback, long timeoutSeconds) {
        try {
            return future.get(timeoutSeconds, TimeUnit.SECONDS);
        } catch (Exception e) {
            return fallback;
        }
    }

    private static String encodeSegment(String segment) {
        return URLEncoder.encode(segment, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static String resolveLicense(JsonObject license) {
        if (license == null) return null;
        String spdx = str(license, "spdx_id", null);
        if (spdx != null && !spdx.isEmpty() && !"NOASSERTION".equalsIgnoreCase(spdx)) return spdx;
        String name = str(license, "name", null);
        return name != null && !"Other".equalsIgnoreCase(name) ? name : null;
    }

    private static String firstLine(String msg) {
        if (msg == null) return "";
        String clean = msg.replace('\r', '\n').trim();
        int idx = clean.indexOf('\n');
        return (idx >= 0 ? clean.substring(0, idx) : clean).trim();
    }

    private static JsonObject obj(JsonObject o, String key) {
        if (o == null || !o.has(key) || !o.get(key).isJsonObject()) return null;
        return o.getAsJsonObject(key);
    }

    private static String str(JsonObject o, String key, String fallback) {
        if (o == null || !o.has(key) || o.get(key).isJsonNull()) return fallback;
        JsonElement el = o.get(key);
        if (!el.isJsonPrimitive()) return fallback;
        String v = el.getAsString();
        return v.isBlank() ? fallback : v;
    }

    private static long lng(JsonObject o, String key, long fallback) {
        if (o == null || !o.has(key) || !o.get(key).isJsonPrimitive()) return fallback;
        try {
            return o.get(key).getAsLong();
        } catch (Exception e) {
            return fallback;
        }
    }

    private static boolean bool(JsonObject o, String key, boolean fallback) {
        if (o == null || !o.has(key) || !o.get(key).isJsonPrimitive()) return fallback;
        try {
            return o.get(key).getAsBoolean();
        } catch (Exception e) {
            return fallback;
        }
    }

    private static final class ContributorsPart {
        final List<Contributor> items;
        final boolean truncated;

        ContributorsPart(List<Contributor> items, boolean truncated) {
            this.items = items;
            this.truncated = truncated;
        }
    }

    private static final class CachedFetch {
        final FetchResult result;
        final long expiresAt;

        CachedFetch(FetchResult result, long expiresAt) {
            this.result = result;
            this.expiresAt = expiresAt;
        }
    }
}
