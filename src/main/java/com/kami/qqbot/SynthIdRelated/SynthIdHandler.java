package com.kami.qqbot.SynthIdRelated;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.kami.qqbot.QQApi;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** 异步检测收到的 QQ 图片附件；每条消息阳性时最多提醒一次。 */
public final class SynthIdHandler {
    private final SynthIdApi detector;
    private final QQApi qq;
    private final AtomicInteger sequence;
    private final LinkedHashMap<String, Boolean> seen = new LinkedHashMap<>();
    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(32), task -> {
                Thread thread = new Thread(task, "synthid-check"); thread.setDaemon(true); return thread;
            });

    public SynthIdHandler(String key, QQApi qq, AtomicInteger sequence) {
        this(new SynthIdApi(key), qq, sequence);
    }

    public SynthIdHandler(SynthIdApi detector, QQApi qq, AtomicInteger sequence) {
        this.detector = detector; this.qq = qq; this.sequence = sequence;
        if (!detector.enabled()) System.err.println("[SynthID] 未配置 OpenAI API Key，图片检测未启用");
    }

    /** 异步检测消息中的图片附件；返回 true 表示消息含图片附件并已交由检测流程处理。 */
    public boolean handle(JsonObject message, String messagesPath, String msgId) {
        List<String> images = imageUrls(message);
        if (images.isEmpty()) return false;
        if (!detector.enabled()) return true;
        synchronized (seen) {
            String id = messagesPath + ":" + msgId;
            if (seen.containsKey(id)) return true;
            try {
                long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(3);
                worker.execute(() -> check(images, messagesPath, msgId, deadline));
                seen.put(id, true);
                if (seen.size() > 1024) seen.remove(seen.keySet().iterator().next());
            } catch (RejectedExecutionException e) {
                System.err.println("[SynthID] 检测队列已满，跳过本条图片消息");
            }
        }
        return true;
    }

    private void check(List<String> images, String path, String msgId, long deadline) {
        for (String image : images) {
            if (System.nanoTime() >= deadline) { System.err.println("[SynthID] 跳过等待过久的图片任务"); return; }
            boolean detected;
            try { detected = detector.detect(image); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); return; }
            catch (Exception e) { System.err.println("[SynthID] 检测失败: " + e.getMessage()); continue; }
            if (!detected) continue;
            try { qq.sendText(path, "检测到SynthID水印⚠️", msgId, sequence.getAndIncrement()); }
            catch (Exception e) { System.err.println("[SynthID] 阳性提醒发送失败"); }
            return;
        }
    }

    private static List<String> imageUrls(JsonObject message) {
        List<String> urls = new ArrayList<>();
        if (!message.has("attachments") || !message.get("attachments").isJsonArray()) return urls;
        for (JsonElement item : message.getAsJsonArray("attachments")) {
            if (!item.isJsonObject()) continue;
            JsonObject file = item.getAsJsonObject();
            String type = text(file, "content_type").toLowerCase(java.util.Locale.ROOT);
            String name = text(file, "filename").toLowerCase(java.util.Locale.ROOT);
            String url = text(file, "url");
            if ((type.startsWith("image/") || name.matches(".*\\.(png|jpe?g|webp|gif)$")) && !url.isBlank()
                    && !urls.contains(url)) urls.add(url);
        }
        return urls;
    }

    private static String text(JsonObject value, String key) {
        JsonElement entry = value.get(key);
        return entry != null && entry.isJsonPrimitive() ? entry.getAsString() : "";
    }
}
