package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.service.AnswerMediaCards.Ref;
import com.peng.tingshu.album.client.AlbumInfoFeignClient;
import com.peng.tingshu.vo.album.BatchCoverQuery;
import jakarta.annotation.PreDestroy;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class AiMediaCoverService {
    private static final String NONE = "__NONE__";
    private static final String REVISION = "media:cover:revision";
    private static final DefaultRedisScript<Long> FILL = new DefaultRedisScript<>("""
            if (redis.call('get',KEYS[1]) or '0') ~= ARGV[1] then return 0 end
            for i=2,#KEYS do redis.call('set',KEYS[i],ARGV[2*i-2],'EX',ARGV[2*i-1]) end
            return 1
            """, Long.class);
    private final AlbumInfoFeignClient albums;
    private final StringRedisTemplate redis;
    private final ThreadPoolExecutor workers = new ThreadPoolExecutor(4, 8, 30, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(64), task -> {
                Thread thread = new Thread(task, "ai-media-worker");
                thread.setDaemon(true);
                return thread;
            });

    public AiMediaCoverService(AlbumInfoFeignClient albums, StringRedisTemplate redis) {
        this.albums = albums;
        this.redis = redis;
    }

    FutureTask<Void> submit(Collection<Ref> refs, boolean fresh, long deadline, Consumer<Map<Ref,String>> complete) {
        var context = com.peng.tingshu.common.trace.TraceContext.snapshot();
        FutureTask<Void> task = new FutureTask<>(() -> {
            Map<Ref,String> result = new HashMap<>();
            List<Ref> unique = new ArrayList<>(new LinkedHashSet<>(refs));
            try (var ignored = com.peng.tingshu.common.trace.TraceContext.open(context)) {
                for (int offset = 0; offset < unique.size() && active(deadline); offset += 50) {
                    resolve(unique.subList(offset, Math.min(offset + 50, unique.size())), fresh, deadline, result);
                }
            } catch (RuntimeException failure) {
                log.debug("AI封面批量读取未完成", failure);
            }
            if (active(deadline)) complete.accept(result);
            return null;
        });
        try { workers.execute(task); }
        catch (RejectedExecutionException full) {
            task.cancel(false);
            complete.accept(Map.of());
        }
        return task;
    }

    void stop(FutureTask<Void> task) {
        task.cancel(true);
        workers.remove(task);
    }

    private boolean active(long deadline) {
        return !Thread.currentThread().isInterrupted() && System.nanoTime() < deadline;
    }

    private Map<Ref,String> cached(Collection<Ref> refs) {
        Map<Ref,String> hits = new HashMap<>();
        if (refs.isEmpty()) return hits;
        List<Ref> ordered = List.copyOf(refs);
        try {
            List<String> values = redis.opsForValue().multiGet(ordered.stream().map(Ref::key).toList());
            if (values != null && values.size() == ordered.size()) {
                for (int index = 0; index < ordered.size(); index++) {
                    if (values.get(index) != null) hits.put(ordered.get(index), values.get(index));
                }
            }
        } catch (RuntimeException failure) { log.debug("封面热缓存读取失败", failure); }
        return hits;
    }

    private record TrackEntry(Ref parent, String own) {
        static TrackEntry parse(String encoded) {
            if (encoded == null) return null;
            int separator = encoded.indexOf('|');
            if (separator < 1) return null;
            try {
                long id = Long.parseLong(encoded.substring(0, separator));
                return id > 0 ? new TrackEntry(new Ref("album", id), encoded.substring(separator + 1)) : null;
            } catch (NumberFormatException ignored) { return null; }
        }
    }

    private void resolve(List<Ref> refs, boolean fresh, long deadline, Map<Ref,String> result) {
        Map<Ref,String> hits = fresh ? new HashMap<>() : cached(refs);
        Map<Ref,TrackEntry> tracks = new HashMap<>();
        Set<Ref> parents = new LinkedHashSet<>();
        for (Ref ref : refs) {
            if (!"track".equals(ref.kind())) continue;
            TrackEntry entry = TrackEntry.parse(hits.get(ref));
            if (entry != null) {
                tracks.put(ref, entry);
                if (!hits.containsKey(entry.parent())) parents.add(entry.parent());
            }
        }
        hits.putAll(cached(parents));
        List<Long> albumIds = new ArrayList<>();
        List<Long> trackIds = new ArrayList<>();
        for (Ref ref : refs) {
            if ("album".equals(ref.kind())) {
                if (hits.containsKey(ref)) putCover(result, ref, hits.get(ref));
                else albumIds.add(ref.id());
            } else {
                TrackEntry entry = tracks.get(ref);
                if (entry == null || !hits.containsKey(entry.parent())) trackIds.add(ref.id());
                else putCover(result, ref, entry.own().isEmpty() ? hits.get(entry.parent()) : entry.own());
            }
        }
        if ((albumIds.isEmpty() && trackIds.isEmpty()) || !active(deadline)) return;
        String revision;
        try { revision = Objects.toString(redis.opsForValue().get(REVISION), "0"); }
        catch (RuntimeException cacheUnavailable) { revision = null; }
        if (!active(deadline)) return;
        long budget = Math.max(1, TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime()));
        var options = new feign.Request.Options(Math.min(300, budget), TimeUnit.MILLISECONDS, budget, TimeUnit.MILLISECONDS, false);
        var rpc = albums.batchCovers(new BatchCoverQuery(albumIds, trackIds), options);
        if (!active(deadline) || rpc == null || !Integer.valueOf(200).equals(rpc.getCode()) || rpc.getData() == null) return;
        var batch = rpc.getData();
        Map<Ref,String> writes = new HashMap<>();
        batch.albumCovers().forEach((id, cover) -> {
            Ref album = new Ref("album", id);
            putCover(result, album, cover);
            writes.put(album, cover == null ? NONE : cover);
        });
        batch.trackCovers().forEach((id, track) -> {
            Ref ref = new Ref("track", id);
            putCover(result, ref, track.coverUrl());
            String own = track.inherited() ? "" : Objects.toString(track.coverUrl(), NONE);
            writes.put(ref, track.albumId() + "|" + own);
        });
        if (revision != null && active(deadline) && !writes.isEmpty()) {
            try {
                List<String> keys = new ArrayList<>(List.of(REVISION));
                List<String> args = new ArrayList<>(List.of(revision));
                writes.forEach((ref, value) -> {
                    keys.add(ref.key());
                    args.add(value);
                    long ttl = NONE.equals(value) || value.endsWith("|" + NONE) ? 180 : 1200 + ThreadLocalRandom.current().nextInt(121);
                    args.add(Long.toString(ttl));
                });
                redis.execute(FILL, keys, args.toArray());
            } catch (RuntimeException failure) { log.debug("封面热缓存写入失败", failure); }
        }
    }

    private void putCover(Map<Ref,String> result, Ref ref, String cover) {
        if (cover != null && !NONE.equals(cover)) result.put(ref, cover);
    }

    Map<Ref,String> history(Collection<Ref> refs) {
        if (refs.isEmpty()) return Map.of();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(1);
        var ready = new CompletableFuture<Map<Ref,String>>();
        var task = submit(refs, true, deadline, ready::complete);
        try { return ready.get(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS); }
        catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); return Map.of(); }
        catch (TimeoutException | ExecutionException unavailable) { return Map.of(); }
        finally { stop(task); }
    }

    @PreDestroy
    void close() { workers.shutdownNow(); }
}
