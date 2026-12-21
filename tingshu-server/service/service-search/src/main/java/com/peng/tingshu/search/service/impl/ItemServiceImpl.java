package com.peng.tingshu.search.service.impl;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.elasticsearch.core.search.Hit;
import com.alibaba.fastjson.JSONObject;
import com.google.common.collect.Lists;
import com.peng.tingshu.album.client.AlbumInfoFeignClient;
import com.peng.tingshu.common.constant.RedisConstant;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.trace.TraceContext;
import com.peng.tingshu.common.util.PinYinUtils;
import com.peng.tingshu.model.album.AlbumInfo;
import com.peng.tingshu.model.album.BaseCategoryView;
import com.peng.tingshu.model.search.AlbumInfoIndex;
import com.peng.tingshu.model.search.AttributeValueIndex;
import com.peng.tingshu.model.search.SuggestIndex;
import com.peng.tingshu.search.executor.ExpireThreadExecutor;
import com.peng.tingshu.search.factory.ScheduleTaskThreadPoolFactory;
import com.peng.tingshu.search.repository.AlbumInfoIndexRepository;
import com.peng.tingshu.search.repository.SuggestIndexRepository;
import com.peng.tingshu.search.runnable.RebuildBloomFilterRunnable;
import com.peng.tingshu.search.service.ItemService;
import com.peng.tingshu.user.client.UserInfoFeignClient;
import com.peng.tingshu.vo.album.AlbumStatVo;
import com.peng.tingshu.vo.album.TrackListVo;
import com.peng.tingshu.vo.search.AlbumInfoIndexVo;
import com.peng.tingshu.vo.user.UserInfoVo;
import jakarta.annotation.PostConstruct;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.redisson.api.RBloomFilter;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.elasticsearch.core.suggest.Completion;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Service;
import org.springframework.util.Assert;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;

@Slf4j
@Service
@SuppressWarnings({"unchecked", "rawtypes"})
public class ItemServiceImpl implements ItemService {

    @Autowired
    private AlbumInfoIndexRepository albumInfoIndexRepository;
    @Autowired
    private SuggestIndexRepository suggestIndexRepository;
    @Autowired
    private ThreadPoolExecutor threadPoolExecutor;
    @Autowired
    private StringRedisTemplate redisTemplate;
    @Autowired
    private ItemServiceImpl itemServiceImpl;
    @Autowired
    private ExecutorService executorService;

    @Autowired
    private AlbumInfoFeignClient albumInfoFeignClient;
    @Autowired
    private UserInfoFeignClient userInfoFeignClient;
    @Autowired
    private ElasticsearchClient elasticsearchClient;
    @Autowired
    private RedissonClient redissonClient;

    @Autowired
    private RBloomFilter<Long> bloomFilter;

    @org.springframework.beans.factory.annotation.Value("${app.search.suggest-read-index:suggestinfo_read}")
    private String suggestIndexName;
    @org.springframework.beans.factory.annotation.Value("${app.search.exclude-labeled-demo:true}")
    private boolean excludeLabeledDemo;

    // 定义一个本地Map缓存
    Map<Long, Map<String, Object>> localCache = new HashMap<>();
    // 创建线程池
    ThreadLocal<String> reentrantLockTokenThreadLocal = new ThreadLocal<>();

    @PostConstruct   // 启动布隆过滤器的重建方法启动
    public void initRebuildBloomFilter() {
        // 单线程调度
//        Executors.newSingleThreadScheduledExecutor().scheduleWithFixedDelay(
//                new RebuildBloomFilterRunnable(redissonClient, redisTemplate, itemServiceImpl),
//                0,
//                7,
//                TimeUnit.DAYS
//        );

        //利用自定义的线程工厂调度任务
        ScheduleTaskThreadPoolFactory instance = ScheduleTaskThreadPoolFactory.getINSTANCE();
        Long taskFirstTime = instance.diffTime(System.currentTimeMillis());
        instance.execute(
                new RebuildBloomFilterRunnable(redissonClient, redisTemplate, itemServiceImpl),
                taskFirstTime,
                TimeUnit.MILLISECONDS
        );
    }

    @Override
    @SneakyThrows
    public void batchAlbumOnSale() {
        RLock rebuildLock = redissonClient.getLock("search:index:rebuild:lock");
        if (!rebuildLock.tryLock()) {
            throw new GuiguException(409, "专辑索引恢复正在执行，请勿重复提交");
        }
        ExecutorService workers = Executors.newFixedThreadPool(4,
                Thread.ofPlatform().name("album-index-", 0).factory());
        try {
            List<Long> albumIds = getAlbumInfoIdList();
            if (albumIds == null) {
                throw new GuiguException(503, "无法获取专辑列表，请稍后重试");
            }
            for (List<Long> batch : Lists.partition(albumIds, 16)) {
                List<Future<?>> tasks = new ArrayList<>();
                for (Long albumId : batch) {
                    tasks.add(workers.submit(TraceContext.wrap(() -> albumOnSale(albumId))));
                }
                for (Future<?> task : tasks) {
                    task.get();
                }
            }
            log.info("专辑索引恢复完成，数量：{}", albumIds.size());
        } finally {
            workers.shutdownNow();
            rebuildLock.unlock();
        }
    }

    @SneakyThrows
    @Override
    public void albumOnSale(Long albumId) {
        AlbumInfoIndex albumInfoIndex = new AlbumInfoIndex();
        Long startTime = System.currentTimeMillis();
        CompletableFuture<AlbumInfo> albumTask = CompletableFuture.supplyAsync(() -> {
            AlbumInfo albumInfo = albumInfoFeignClient.getAlbumInfoAndAttrValue(albumId).getData();
            Assert.notNull(albumInfo, "远程调用专辑微服务获取专辑信息失败");
            if (!"1".equals(albumInfo.getIsOpen()) || !"0301".equals(albumInfo.getStatus())) {
                throw new GuiguException(400, "未公开专辑不能上架");
            }
            BeanUtils.copyProperties(albumInfo, albumInfoIndex);
            albumInfoIndex.setCreateTime(albumInfo.getCreateTime());
            List<AttributeValueIndex> attributes = new ArrayList<>();
            if (albumInfo.getAlbumAttributeValueVoList() != null) {
                albumInfo.getAlbumAttributeValueVoList().forEach(value -> {
                    AttributeValueIndex attribute = new AttributeValueIndex();
                    attribute.setAttributeId(value.getAttributeId());
                    attribute.setValueId(value.getValueId());
                    attributes.add(attribute);
                });
            }
            albumInfoIndex.setAttributeValueIndexList(attributes);
            return albumInfo;
        }, executorService);
        CompletableFuture<Void> userTask = albumTask.thenAcceptAsync(albumInfo -> {
            UserInfoVo creator = findCreator(albumInfo.getUserId());
            if (creator != null) {
                albumInfoIndex.setAnnouncerName(creator.getNickname());
            } else {
                log.warn("专辑 {} 的创作者资料缺失，索引保留空创作者", albumId);
            }
        }, executorService);
        CompletableFuture<Void> categoryTask = CompletableFuture.runAsync(() -> {
            BaseCategoryView category = albumInfoFeignClient.getAlbumCategory(albumId).getData();
            Assert.notNull(category, "远程调用专辑微服务获取分类信息失败");
            albumInfoIndex.setCategory1Id(category.getCategory1Id());
            albumInfoIndex.setCategory2Id(category.getCategory2Id());
            albumInfoIndex.setCategory3Id(category.getCategory3Id());
        }, executorService);
        CompletableFuture<Void> statisticsTask = CompletableFuture.runAsync(() -> {
            AlbumStatVo statistics = albumInfoFeignClient.getAlbumStat(albumId).getData();
            Assert.notNull(statistics, "远程调用专辑微服务获取专辑统计信息失败");
            albumInfoIndex.setPlayStatNum(statistics.getPlayStatNum());
            albumInfoIndex.setSubscribeStatNum(statistics.getSubscribeStatNum());
            albumInfoIndex.setBuyStatNum(statistics.getBuyStatNum());
            albumInfoIndex.setCommentStatNum(statistics.getCommentStatNum());
        }, executorService);
        CompletableFuture.allOf(albumTask, userTask, categoryTask, statisticsTask)
                .orTimeout(35, TimeUnit.SECONDS).join();

        // 3.将文档对象存储到es中
        Long endTime = System.currentTimeMillis();
        log.info("专辑:{}上架到es耗时：{}ms", albumId, endTime - startTime);
        albumInfoIndexRepository.save(albumInfoIndex);
        bloomFilter.add(albumId);
        redisTemplate.delete(RedisConstant.ALBUM_INFO_PREFIX + albumId);

        // 像suggestInfo索引库中保存数据
        SuggestIndex suggestIndex = new SuggestIndex();
        suggestIndex.setId(albumInfoIndex.getId().toString());
        suggestIndex.setType("album");
        suggestIndex.setRefId(albumInfoIndex.getId());
        suggestIndex.setTitle(albumInfoIndex.getAlbumTitle());
        suggestIndex.setTitleNormalized(normalizeSuggestText(albumInfoIndex.getAlbumTitle()));
        suggestIndex.setSubtitle(albumInfoIndex.getAnnouncerName());
        suggestIndex.setCoverUrl(albumInfoIndex.getCoverUrl());
        // 专辑标题：我喜欢纯音乐
        suggestIndex.setKeyword(new Completion(new String[]{albumInfoIndex.getAlbumTitle()}));  // 我喜欢纯音乐
        suggestIndex.setKeywordPinyin(new Completion(new String[]{PinYinUtils.toHanyuPinyin(albumInfoIndex.getAlbumTitle())}));  //  woxihuhancunyinyue
        suggestIndex.setKeywordSequence(new Completion(new String[]{PinYinUtils.getFirstLetter(albumInfoIndex.getAlbumTitle())})); // wxhcyy
        suggestIndexRepository.save(suggestIndex);
        indexTracks(albumInfoIndex);
        refreshCreatorSuggestion(albumTask.join().getUserId());
    }

    private void indexTracks(AlbumInfoIndex albumInfoIndex) {
        Result<List<TrackListVo>> trackResult = albumInfoFeignClient.getTrackListByAlbumId(albumInfoIndex.getId());
        if (trackResult == null || !Integer.valueOf(200).equals(trackResult.getCode()) || trackResult.getData() == null) {
            throw new GuiguException(503, "声音目录暂不可用，保留现有搜索建议等待重试");
        }
        List<Long> visibleTrackIds = new ArrayList<>();
        for (TrackListVo track : trackResult.getData()) {
            if (track == null || track.getTrackId() == null || track.getTrackId() <= 0
                    || !Objects.equals(track.getAlbumId(), albumInfoIndex.getId())) {
                throw new GuiguException(503, "声音目录归属不一致，停止清理搜索建议");
            }
            if (!"1".equals(track.getIsOpen()) || !"0501".equals(track.getStatus())) continue;
            visibleTrackIds.add(track.getTrackId());
            SuggestIndex trackSuggest = new SuggestIndex();
            trackSuggest.setId("track-" + track.getTrackId());
            trackSuggest.setType("track");
            trackSuggest.setRefId(track.getTrackId());
            trackSuggest.setAlbumId(albumInfoIndex.getId());
            trackSuggest.setTitle(track.getTrackTitle());
            trackSuggest.setTitleNormalized(normalizeSuggestText(track.getTrackTitle()));
            trackSuggest.setSubtitle(albumInfoIndex.getAlbumTitle() + " · " + albumInfoIndex.getAnnouncerName());
            trackSuggest.setCoverUrl(StringUtils.hasText(track.getCoverUrl()) ? track.getCoverUrl() : albumInfoIndex.getCoverUrl());
            trackSuggest.setKeyword(new Completion(new String[]{track.getTrackTitle()}));
            trackSuggest.setKeywordPinyin(new Completion(new String[]{PinYinUtils.toHanyuPinyin(track.getTrackTitle())}));
            trackSuggest.setKeywordSequence(new Completion(new String[]{PinYinUtils.getFirstLetter(track.getTrackTitle())}));
            suggestIndexRepository.save(trackSuggest);
        }
        removeStaleTrackSuggestions(albumInfoIndex.getId(), visibleTrackIds);
        Result<List<TrackListVo>> latest = albumInfoFeignClient.getTrackListByAlbumId(albumInfoIndex.getId());
        if (latest == null || !Integer.valueOf(200).equals(latest.getCode()) || latest.getData() == null
                || !trackSyncSnapshot(trackResult.getData(), albumInfoIndex.getId())
                .equals(trackSyncSnapshot(latest.getData(), albumInfoIndex.getId()))) {
            throw new GuiguException(503, "声音目录在同步期间变化，请重新同步");
        }
    }

    private Set<String> trackSyncSnapshot(List<TrackListVo> tracks, Long albumId) {
        if (tracks == null) {
            throw new GuiguException(503, "声音目录暂不可用，保留现有搜索建议等待重试");
        }
        Set<String> snapshot = new TreeSet<>();
        for (TrackListVo track : tracks) {
            if (track == null || track.getTrackId() == null || track.getTrackId() <= 0
                    || !Objects.equals(track.getAlbumId(), albumId)) {
                throw new GuiguException(503, "声音目录归属不一致，停止清理搜索建议");
            }
            snapshot.add(String.join("\u0000",
                    String.valueOf(track.getTrackId()),
                    String.valueOf(track.getAlbumId()),
                    Objects.toString(track.getTrackTitle(), ""),
                    Objects.toString(track.getCoverUrl(), ""),
                    Objects.toString(track.getStatus(), ""),
                    Objects.toString(track.getIsOpen(), "")));
        }
        return snapshot;
    }

    @Override
    public void refreshCreatorSuggestion(Long userId) {
        if (userId == null || userId <= 0) throw new GuiguException(503, "创作者归属信息缺失");
        Result<com.peng.tingshu.vo.user.PublicCreatorVo> result = userInfoFeignClient.creator(userId);
        if (result != null && Integer.valueOf(404).equals(result.getCode())) {
            suggestIndexRepository.deleteById("creator-" + userId);
            return;
        }
        if (result == null || !Integer.valueOf(200).equals(result.getCode()) || result.getData() == null
                || !Objects.equals(result.getData().id(), userId)) {
            throw new GuiguException(503, "创作者公开资料暂不可用");
        }
        saveCreatorSuggestion(result.getData());
    }

    @SneakyThrows
    private void removeStaleTrackSuggestions(Long albumId, List<Long> visibleTrackIds) {
        var query = new co.elastic.clients.elasticsearch._types.query_dsl.BoolQuery.Builder()
                .filter(filter -> filter.term(term -> term.field("type").value("track")))
                .filter(filter -> filter.term(term -> term.field("albumId").value(albumId)));
        if (!visibleTrackIds.isEmpty()) {
            query.mustNot(filter -> filter.terms(terms -> terms.field("refId")
                    .terms(values -> values.value(visibleTrackIds.stream()
                            .map(co.elastic.clients.elasticsearch._types.FieldValue::of).toList()))));
        }
        var result = elasticsearchClient.deleteByQuery(request -> request.index(suggestIndexName)
                .query(query.build()._toQuery()).refresh(true));
        if (Boolean.TRUE.equals(result.timedOut()) || !result.failures().isEmpty() || result.versionConflicts() > 0) {
            throw new GuiguException(503, "旧声音建议清理未完成，请重试");
        }
    }

    private String normalizeSuggestText(String value) {
        if (value == null) return null;
        return java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFKC)
                .replaceAll("[\\p{Punct}\\p{IsPunctuation}\\s]+", "")
                .toLowerCase(Locale.ROOT);
    }

    private void saveCreatorSuggestion(com.peng.tingshu.vo.user.PublicCreatorVo creator) {
        if (creator.id() == null || !StringUtils.hasText(creator.nickname())) return;
        SuggestIndex suggestIndex = new SuggestIndex();
        suggestIndex.setId("creator-" + creator.id());
        suggestIndex.setType("creator");
        suggestIndex.setRefId(creator.id());
        suggestIndex.setTitle(creator.nickname());
        suggestIndex.setTitleNormalized(normalizeSuggestText(creator.nickname()));
        suggestIndex.setSubtitle("创作者");
        suggestIndex.setCoverUrl(creator.avatarUrl());
        suggestIndex.setKeyword(new Completion(new String[]{creator.nickname()}));
        suggestIndex.setKeywordPinyin(new Completion(new String[]{PinYinUtils.toHanyuPinyin(creator.nickname())}));
        suggestIndex.setKeywordSequence(new Completion(new String[]{PinYinUtils.getFirstLetter(creator.nickname())}));
        suggestIndexRepository.save(suggestIndex);
    }

    @Override
    public void albumOffSale(Long albumId) {
        try {
            albumInfoIndexRepository.deleteById(albumId);
            suggestIndexRepository.deleteById(albumId.toString());
            removeStaleTrackSuggestions(albumId, List.of());
            redisTemplate.delete(RedisConstant.ALBUM_INFO_PREFIX + albumId);
            log.info("专辑下架成功");
        } catch (Exception e) {
            log.error("专辑下架失败");
            throw new GuiguException(503, "专辑下架失败，请稍后重试");
        }
    }

    @Override
    public void batchAlbumOffSale() {
        try {
            albumInfoIndexRepository.deleteAll();
            suggestIndexRepository.deleteAll();
            log.info("专辑批量下架成功");
        } catch (Exception e) {
            log.error("专辑批量下架失败");
        }
    }

    @Override
    @org.peng.cache.annotation.PengCacheable(
            cacheKey = RedisConstant.ALBUM_INFO_PREFIX + "#{#args[0]}",
            lockKey = RedisConstant.ALBUM_LOCK_SUFFIX + "#{#args[0]}",
            bloomKey = "#{#args[0]}", enableBloomFilter = false, enableLock = true)
    public Map<String, Object> getAlbumInfo(Long albumId) {
//        return getDistroCacheAndLockFinallyRedisVersion(albumId);
//         return getDistroCacheAndLockFinallyRedissonVersion1(albumId);
         return getAlbumInfoFromDb(albumId);
    }

     /*
         正确流程应该是：
         1. 加锁(setIfAbsent with token)
         2. 启动续期线程
         3. 执行业务
         4. 停止续期
         5. 删除锁(验证token)
     */
    private Map getDistroCacheAndLockFinallyRedisVersion(Long albumId) {

        boolean contains = bloomFilter.contains(albumId);
        if(!contains) {
            log.info("布隆过滤器中没有该数据");
            return null;
        }

        // 1.定义变量
        String cacheKey = RedisConstant.CACHE_INFO_PREFIX + albumId;
        String lockKey = RedisConstant.ALBUM_LOCK_SUFFIX + albumId;
        String token = "";
        Boolean acquireLockFlag = false;

        // 2.查询分布式缓存
        String resultFromCache = redisTemplate.opsForValue().get(cacheKey);

        // 3.判断缓存是否存在
        if(!StringUtils.isEmpty(resultFromCache)) {
            return JSONObject.parseObject(resultFromCache, Map.class);
        }

        // 4.缓存未命中，准备查询数据库
        // 4.1 从ThreadLocal中获取token(判断是否是递归进来的)
        String s = reentrantLockTokenThreadLocal.get();
        // 4.2 如果是递归进来的线程
        if(!StringUtils.isEmpty(s)) {
            token = s;
            acquireLockFlag = true;
        } else {
            // 4.3 第一次进来
            token = UUID.randomUUID().toString().replace("-", "");
            // 4.4 加分布式锁
            // 服务端给锁一个过期时间  避免死锁发生
            acquireLockFlag = redisTemplate.opsForValue().setIfAbsent(lockKey, token, 30, TimeUnit.SECONDS);
        }

        // 5.加分布式锁成功
        if(acquireLockFlag) {
            // 利用多线程开始进行锁续期，防止锁自动过期而不是我对它进行删除
            ExpireThreadExecutor expireThreadExecutor = new ExpireThreadExecutor(redisTemplate, albumId);
            expireThreadExecutor.renewal(30L, TimeUnit.SECONDS);

            Map<String, Object> albumInfoFromDb;
            try {
                long ttl = 0L;
                // 5.1 从数据库查询数据
                albumInfoFromDb = getAlbumInfoFromDb(albumId);
                if (!albumInfoFromDb.isEmpty()) {
                    // 如果获取数据成功--->给该数据在redis中存储一个较长的时间
                    // 这个数据是存在的，提供一个时间较长的缓存
                    ttl = 60 * 60 * 24 * 7L;
                } else {
                    // 如果获取数据失败--->给该数据在redis中存储一个较短的时间
                    // 这个数据是不存在的，预防缓存穿透为缓存提供一个时间较短的空值
                    ttl = 60 * 60 * 2;
                }
                // 5.2 将查询到的数据存储到redis中
                redisTemplate.opsForValue().set(cacheKey, JSONObject.toJSONString(albumInfoFromDb), ttl, TimeUnit.SECONDS);
            } finally {
                // 5.3 释放锁
                // 判断是不是自己加的锁，是自己加的锁才删除。否则不能删除
                String luaScript = "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end";
                Long execute = redisTemplate.execute(new DefaultRedisScript<Long>(luaScript, Long.class), Arrays.asList(lockKey), token);
                if(execute == 0 ) {
                    log.error("释放锁失败");
                } else {
                    log.info("释放锁成功");
                }

                // 5.4 从ThreadLocal移除token令牌
                reentrantLockTokenThreadLocal.remove();

                // 5.5 结束续费任务
                expireThreadExecutor.cancelRenewal();
            }
            // 5.6 返回数据给前端
            return albumInfoFromDb;
        } else {
            // 6.加分布式锁失败，没抢到锁
            // 6.1.等同步时间
            try {
                Thread.sleep(200);// 一定要压测得到准确值
            } catch (InterruptedException e) {
                throw new RuntimeException(e);
            }

            // 6.2 查询缓存--正常99%的情况下200ms之后的缓存一定是有数据。所以直接返回出去即可
            String firstCacheStr = redisTemplate.opsForValue().get(cacheKey);
            if (!StringUtils.isEmpty(firstCacheStr)) {
                return JSONObject.parseObject(firstCacheStr, Map.class);
            }

            // 6.3 解决1%极端情况（抢到锁的线程在将数据库中的数据同步到缓存的时候出现了问题，导致缓存没有）
            while (true) {  // 通过监控工具排查定位cpu飙升原因  // 兜底---自旋就是while[自旋+可重复入]
                // 6.4查询缓存的作用：主要是为了解决，递归进去的线程将数据同步到缓存之后，其它线程还要抢锁。
                String doubleCacheStr = redisTemplate.opsForValue().get(cacheKey);
                // 6.5 如果有，要在while..true抢锁的线程不用在抢锁。直接将递归进去的线程放到缓存中的数据返回即可。
                if (!StringUtils.isEmpty(doubleCacheStr)) {
                    return JSONObject.parseObject(doubleCacheStr);
                }
                // 6.6 抢锁
                Boolean acquireLock = redisTemplate.opsForValue().setIfAbsent(lockKey, token, 30, TimeUnit.SECONDS);
                if (acquireLock) {
                    reentrantLockTokenThreadLocal.set(token); //将该线程加锁的令牌存放到ThreadLocal.主要解决递归进去的线程不在加锁。【保证可重入锁】
                    break; // 退出循环
                }
            }

            // 7.重新递归进去查询数据库
            return getDistroCacheAndLockFinallyRedisVersion(albumId);
        }
    }
    @SneakyThrows
    private Map getDistroCacheAndLockFinallyRedissonVersion1(Long albumId) {
        // 1.定义缓存key
        String cacheKey = RedisConstant.CACHE_INFO_PREFIX + albumId;
        String lockKey = RedisConstant.ALBUM_LOCK_SUFFIX + albumId;
        long ttl = 0L;

        // 2.查询分布式布隆过滤器
        boolean contains = bloomFilter.contains(albumId);
        if(!contains) {
            log.info("当前布隆过滤器中没有该数据");
            return null;
        }
        // 3.查询缓存
        String jsonStrFromRedis = redisTemplate.opsForValue().get(cacheKey);

        // 3.1 缓存命中
        if(!StringUtils.isEmpty(jsonStrFromRedis)) {
            return JSONObject.parseObject(jsonStrFromRedis, Map.class);
        }
        // 3.2 缓存未命中 查询数据库
        // 3.2.1 添加分布式锁
        RLock lock = redissonClient.getLock(lockKey);
        boolean accquireLockFlag = lock.tryLock(); // 非堵塞 还能续期
        if (accquireLockFlag) {
            try {
                // 3.2.2 回源查询数据
                Map<String, Object> albumInfoFromDb = getAlbumInfoFromDb(albumId);
                if (albumInfoFromDb != null) {
                    // 3.2.3 同步数据到缓存中去
                    ttl = 60 * 60 * 24 * 7L;
                } else {
                    ttl = 60 * 60 * 24L;
                }
                // 3.2.3 同步数据到缓存中去
                redisTemplate.opsForValue().set(cacheKey, JSONObject.toJSONString(albumInfoFromDb), ttl, TimeUnit.SECONDS);
                return albumInfoFromDb;
            } finally {
                lock.unlock(); // 释放锁
            }
        } else {
            // 等同步时间之后 查询缓存即可。
            Thread.sleep(200);
            String result = redisTemplate.opsForValue().get(cacheKey);
            if(!StringUtils.isEmpty(result)) {
                return JSONObject.parseObject(result, Map.class);
            }
            return getAlbumInfoFromDb(albumId);
        }
    }
    @NotNull
    private Map<String, Object> getAlbumInfoFromDb(Long albumId) {
        // 1.创建Map对象
        Map<String, Object> map = new ConcurrentHashMap<>();

        CompletableFuture<Void> albumStatCompletableFuture = CompletableFuture.runAsync(new Runnable() {
            @Override
            public void run() {
                log.debug("开始查询专辑统计");
                // 1. 专辑的统计信息
                Result<AlbumStatVo> albumStatResult = albumInfoFeignClient.getAlbumStat(albumId);
                AlbumStatVo albumStatVoData = albumStatResult.getData();
                if (albumStatVoData == null) {
                    throw new GuiguException(201, "远程查询专辑微服务获取专辑统计信息失败");
                }
                map.put("albumStatVo", albumStatVoData);
            }
        }, threadPoolExecutor);

        CompletableFuture<Void> viewCompletableFuture = CompletableFuture.runAsync(new Runnable() {
            @Override
            public void run() {
                log.debug("开始查询专辑分类");
                // 2. 专辑的分类（分类的名字）
                Result<BaseCategoryView> albumCategoryResult = albumInfoFeignClient.getAlbumCategory(albumId);
                BaseCategoryView baseCategoryViewData = albumCategoryResult.getData();
                if (baseCategoryViewData == null) {
                    throw new GuiguException(201, "远程查询专辑微服务获取专辑分类信息失败");
                }
                map.put("baseCategoryView", baseCategoryViewData);
            }
        }, threadPoolExecutor);

        CompletableFuture<Long> albumInfoCompletableFuture = CompletableFuture.supplyAsync(new Supplier<Long>() {
            @Override
            public Long get() {
                log.debug("开始查询专辑基本信息");
                // 3. 专辑基本数据
                Result<AlbumInfo> albumInfoAndAttrValueResult = albumInfoFeignClient.getAlbumInfoAndAttrValue(albumId);
                AlbumInfo albumInfoData = albumInfoAndAttrValueResult.getData();
                if (albumInfoData == null) {
                    throw new GuiguException(201, "远程查询专辑微服务获取专辑基本信息失败");
                }
                map.put("albumInfo", albumInfoData);

                return albumInfoData.getUserId();
            }
        }, threadPoolExecutor);

        CompletableFuture<Void> userCompletableFuture = albumInfoCompletableFuture.thenAcceptAsync(new Consumer<Long>() {
            @Override
            public void accept(Long userId) {
                log.debug("开始查询专辑主播信息");
                // 4.查询专辑对应的主播信息
                UserInfoVo userInfoResultData = findCreator(userId);
                if (userInfoResultData != null) {
                    userInfoResultData.setWxOpenId(null);
                    map.put("announcer", userInfoResultData);
                }
            }
        }, threadPoolExecutor);

        // 等待所有异步任务完成（专辑统计、分类信息、基本信息和主播信息）
        CompletableFuture.allOf(albumStatCompletableFuture, viewCompletableFuture, albumInfoCompletableFuture, userCompletableFuture).join();
        return map;
    }

    @SneakyThrows
    @Override
    public void preRankingToCache() {
        // 1.查询全平台的一级分类id
        Result<List<Long>> c1IdsResult = albumInfoFeignClient.getAllCategory1Id();
        List<Long> c1IdData = c1IdsResult.getData();
        if (CollectionUtils.isEmpty(c1IdData)) {
            throw new GuiguException(201, "远程查询专辑微服务获取一级分类id失败");
        }

        for (Long c1Id : c1IdData) {
            String[] fiveDimension = {"hotScore", "playStatNum", "subscribeStatNum", "buyStatNum", "commentStatNum"};
            for (String dimension : fiveDimension) {
                findRankingList(c1Id, dimension);
            }
        }
    }

    @Override
    public List<AlbumInfoIndexVo> findRankingList(Long c1Id, String dimension) {
        if (c1Id == null || c1Id <= 0 || !Set.of("hotScore", "playStatNum", "subscribeStatNum", "buyStatNum", "commentStatNum").contains(dimension == null ? "" : dimension)) {
            throw new GuiguException(400, "排行榜分类或排序维度无效");
        }
        try {
            List<AlbumInfoIndexVo> result = new ArrayList<>();
            List<co.elastic.clients.elasticsearch._types.FieldValue> cursor = List.of();
            while (result.size() < 10) {
                var searchAfter = cursor;
                SearchResponse<AlbumInfoIndex> response = elasticsearchClient.search(builder -> {
                    builder.index("albuminfo")
                            .query(query -> query.term(term -> term.field("category1Id").value(c1Id)))
                            .sort(sort -> sort.field(field -> field.field(dimension).order(co.elastic.clients.elasticsearch._types.SortOrder.Desc)))
                            .sort(sort -> sort.field(field -> field.field("id").order(co.elastic.clients.elasticsearch._types.SortOrder.Asc)))
                            .size(50);
                    if (!searchAfter.isEmpty()) builder.searchAfter(searchAfter);
                    return builder;
                }, AlbumInfoIndex.class);
                var hits = response.hits().hits();
                if (hits.isEmpty()) break;
                List<AlbumInfoIndex> candidates = hits.stream().map(Hit::source).filter(Objects::nonNull).toList();
                if (!candidates.isEmpty()) {
                    var snapshots = albumInfoFeignClient.knowledgeSnapshots(candidates.stream().map(AlbumInfoIndex::getId).toList());
                    if (snapshots == null || !Integer.valueOf(200).equals(snapshots.getCode()) || snapshots.getData() == null) {
                        throw new GuiguException(503, "排行榜公开状态校验暂不可用");
                    }
                    Map<Long, String> publicTitles = snapshots.getData().stream().filter(com.peng.tingshu.vo.album.KnowledgeSourceSnapshot::eligible)
                            .collect(Collectors.toMap(com.peng.tingshu.vo.album.KnowledgeSourceSnapshot::id, com.peng.tingshu.vo.album.KnowledgeSourceSnapshot::title));
                    candidates.stream().filter(album -> publicTitles.containsKey(album.getId()))
                            .filter(album -> !excludeLabeledDemo || !publicTitles.get(album.getId()).startsWith("演示·"))
                            .limit(10 - result.size()).forEach(album -> {
                        AlbumInfoIndexVo entry = new AlbumInfoIndexVo();
                        BeanUtils.copyProperties(album, entry);
                        entry.setAlbumTitle(publicTitles.get(album.getId()));
                        result.add(entry);
                    });
                }
                if (hits.size() < 50) break;
                var nextCursor = hits.get(hits.size() - 1).sort();
                if (nextCursor.isEmpty() || nextCursor.equals(cursor)) throw new GuiguException(503, "排行榜排序游标不可用");
                cursor = nextCursor;
            }
            try {
                redisTemplate.opsForHash().put(RedisConstant.RANKING_KEY_PREFIX + c1Id, dimension, JSONObject.toJSONString(result));
            } catch (RuntimeException cacheFailure) {
                log.warn("排行榜缓存写入失败，category={}，dimension={}", c1Id, dimension);
            }
            return result;
        } catch (GuiguException failure) {
            throw failure;
        } catch (Exception failure) {
            log.warn("排行榜读取未完成，category={}，dimension={}，原因={}", c1Id, dimension, failure.getClass().getSimpleName());
            throw new GuiguException(503, "排行榜数据暂不可用，请稍后重试");
        }
    }

    @Override
    public List<Long> getAlbumInfoIdList() {
        Result<List<Long>> albumInfoIdList = albumInfoFeignClient.getAlbumInfoIdList();
        List<Long> ids = albumInfoIdList.getData();
        return ids;
    }

    private UserInfoVo findCreator(Long userId) {
        Result<UserInfoVo> response = userInfoFeignClient.getUserInfo(userId);
        if (response != null && Integer.valueOf(404).equals(response.getCode())) {
            return null;
        }
        if (response == null || !Integer.valueOf(200).equals(response.getCode())) {
            throw new GuiguException(503, "创作者资料服务暂不可用");
        }
        return response.getData();
    }

    @Override
    public Boolean rebuildBloomFilter() {
        return null;
    }
}
