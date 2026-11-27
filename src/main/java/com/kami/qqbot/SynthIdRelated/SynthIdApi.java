package com.kami.qqbot.SynthIdRelated;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.SocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** 直接 HTTP 调用 OpenAI 内容来源检测，仅接受 SynthID 阳性结果。 */
public class SynthIdApi {
    private static final URI ENDPOINT = URI.create("https://api.openai.com/v1/content_provenance_checks");
    private static final int MAX_IMAGE_BYTES = 50 * 1024 * 1024;
    private final String apiKey;
    private final HttpClient http = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NEVER)
            .proxy(new ProxySelector() {
                @Override public List<Proxy> select(URI uri) { return List.of(Proxy.NO_PROXY); }
                @Override public void connectFailed(URI uri, SocketAddress address, IOException error) {}
            }).build();

    public SynthIdApi(String apiKey) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        if (this.apiKey.chars().anyMatch(ch -> ch < 33 || ch > 126))
            throw new IllegalArgumentException("OpenAI API Key 包含空白或非 ASCII 字符，请重新复制密钥");
    }
    public boolean enabled() { return !apiKey.isEmpty(); }

    public boolean detect(String attachmentUrl) throws IOException, InterruptedException {
        if (!enabled()) throw new IOException("未配置 OPENAI_API_KEY/openaiApiKey");
        return detectBytes(download(attachmentUrl));
    }

    /** 对内存中的图片字节执行 OpenAI Content Provenance 检测，仅 SynthID 阳性返回 true。 */
    public boolean detectBytes(byte[] image) throws IOException, InterruptedException {
        if (!enabled()) throw new IOException("未配置 OPENAI_API_KEY/openaiApiKey");
        if (image == null || image.length == 0) throw new IOException("图片内容为空");
        if (image.length > MAX_IMAGE_BYTES) throw new IOException("图片超过 50 MiB 限制");
        String mime = imageMime(image);
        if (mime == null) throw new IOException("不支持的图片格式，仅支持 PNG/JPEG/WebP/GIF");
        String boundary = "KamiSynthId" + UUID.randomUUID().toString().replace("-", "");
        String extension = mime.substring(mime.indexOf('/') + 1);
        byte[] prefix = ("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"image."
                + extension + "\"\r\nContent-Type: " + mime + "\r\n\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] suffix = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);
        HttpRequest request = HttpRequest.newBuilder(ENDPOINT).timeout(Duration.ofSeconds(60))
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArrays(Arrays.asList(prefix, image, suffix))).build();
        HttpResponse<byte[]> response = send(request, 1024 * 1024, 65);
        if (response.statusCode() != 200) {
            // 不记录密钥、媒体、签名 URL 或服务端原始响应。
            throw new IOException("SynthID HTTP " + response.statusCode());
        }
        try {
            return detected(JsonParser.parseString(new String(response.body(), StandardCharsets.UTF_8)).getAsJsonObject());
        } catch (RuntimeException e) {
            throw new IOException("SynthID 响应格式无效");
        }
    }

    /** 不使用 C2PA 结果，也不把缺字段、接口错误当成 false。 */
    public static boolean detected(JsonObject result) throws IOException {
        if (result == null || !result.has("results") || !result.get("results").isJsonArray()) {
            throw new IOException("SynthID 响应缺少 results");
        }
        boolean found = false;
        for (JsonElement item : result.getAsJsonArray("results")) {
            if (!item.isJsonObject()) continue;
            JsonObject entry = item.getAsJsonObject();
            String type = primitiveString(entry, "type");
            if (!"synthid".equals(type)) continue;
            found = true;
            String outcome = primitiveString(entry, "outcome");
            if (outcome == null) throw new IOException("SynthID 响应缺少 outcome");
            if ("detected".equals(outcome)) return true;
            if (!"not_detected".equals(outcome)) throw new IOException("SynthID 返回未知结果");
        }
        if (!found) throw new IOException("响应中没有 SynthID 检测结果");
        return false;
    }

    private static String primitiveString(JsonObject entry, String key) {
        JsonElement value = entry.get(key);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
                ? value.getAsString() : null;
    }

    private byte[] download(String value) throws IOException, InterruptedException {
        if (value == null || value.isBlank()) throw new IOException("无效的图片地址");
        URI uri;
        try { uri = URI.create(value.startsWith("//") ? "https:" + value : value); }
        catch (IllegalArgumentException e) { throw new IOException("无效的图片地址"); }
        for (int hop = 0; hop <= 3; hop++) {
            if (!trustedImageUri(uri)) throw new IOException("拒绝非 QQ 图片 CDN 地址");
            HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(20)).GET().build();
            HttpResponse<byte[]> response = send(request, MAX_IMAGE_BYTES, 25);
            int status = response.statusCode();
            if (status == 200) {
                if (response.body().length == 0) throw new IOException("图片内容为空");
                return response.body();
            }
            if (status != 301 && status != 302 && status != 303 && status != 307 && status != 308)
                throw new IOException("图片下载 HTTP " + status);
            String location = response.headers().firstValue("Location").orElseThrow(() -> new IOException("图片跳转地址缺失"));
            try { uri = uri.resolve(location); }
            catch (IllegalArgumentException e) { throw new IOException("无效的图片跳转地址"); }
        }
        throw new IOException("图片跳转次数过多");
    }

    static boolean trustedImageUri(URI uri) {
        if (uri == null || !"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                || uri.getRawUserInfo() != null || (uri.getPort() != -1 && uri.getPort() != 443)) return false;
        String host = uri.getHost().toLowerCase(java.util.Locale.ROOT);
        return host.endsWith(".qq.com") || host.endsWith(".qq.com.cn")
                || host.endsWith(".qpic.cn") || host.endsWith(".qlogo.cn");
    }

    static String imageMime(byte[] bytes) {
        if (bytes == null) return null;
        if (bytes.length >= 8 && (bytes[0] & 255) == 137 && bytes[1] == 80 && bytes[2] == 78 && bytes[3] == 71) return "image/png";
        if (bytes.length >= 3 && (bytes[0] & 255) == 255 && (bytes[1] & 255) == 216 && (bytes[2] & 255) == 255) return "image/jpeg";
        if (bytes.length >= 6 && new String(bytes, 0, 6, StandardCharsets.US_ASCII).matches("GIF8[79]a")) return "image/gif";
        if (bytes.length >= 12 && "RIFF".equals(new String(bytes, 0, 4, StandardCharsets.US_ASCII))
                && "WEBP".equals(new String(bytes, 8, 4, StandardCharsets.US_ASCII))) return "image/webp";
        return null;
    }

    private HttpResponse<byte[]> send(HttpRequest request, int limit, int seconds) throws IOException, InterruptedException {
        CompletableFuture<HttpResponse<byte[]>> future = http.sendAsync(request, info -> new LimitedBody(limit));
        try { return future.get(seconds, TimeUnit.SECONDS); }
        catch (TimeoutException e) { future.cancel(true); throw new IOException("SynthID 请求超时"); }
        catch (ExecutionException e) { throw new IOException("SynthID 网络或响应读取失败"); }
        catch (InterruptedException e) { future.cancel(true); throw e; }
    }

    private static final class LimitedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final int limit;
        private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        private final CompletableFuture<byte[]> result = new CompletableFuture<>();
        private Flow.Subscription subscription;
        LimitedBody(int limit) { this.limit = limit; }
        @Override public CompletionStage<byte[]> getBody() { return result; }
        @Override public void onSubscribe(Flow.Subscription value) { subscription = value; value.request(1); }
        @Override public void onNext(List<ByteBuffer> items) {
            if (result.isDone()) return;
            for (ByteBuffer item : items) {
                if ((long) buffer.size() + item.remaining() > limit) {
                    result.completeExceptionally(new IOException("响应超过大小限制")); subscription.cancel(); return;
                }
                byte[] chunk = new byte[item.remaining()]; item.get(chunk); buffer.write(chunk, 0, chunk.length);
            }
            subscription.request(1);
        }
        @Override public void onError(Throwable error) { result.completeExceptionally(error); }
        @Override public void onComplete() { result.complete(buffer.toByteArray()); }
    }
}
