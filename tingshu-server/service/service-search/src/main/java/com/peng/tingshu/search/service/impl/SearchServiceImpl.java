package com.peng.tingshu.search.service.impl;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.FieldValue;
import co.elastic.clients.elasticsearch._types.SortOrder;
import co.elastic.clients.elasticsearch._types.aggregations.Aggregate;
import co.elastic.clients.elasticsearch._types.aggregations.LongTermsAggregate;
import co.elastic.clients.elasticsearch._types.aggregations.LongTermsBucket;
import co.elastic.clients.elasticsearch._types.aggregations.TopHitsAggregate;
import co.elastic.clients.elasticsearch._types.query_dsl.BoolQuery;
import co.elastic.clients.elasticsearch._types.query_dsl.NestedQuery;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import co.elastic.clients.elasticsearch.core.SearchRequest;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.elasticsearch.core.search.*;
import co.elastic.clients.json.JsonData;
import com.alibaba.fastjson.JSONObject;
import com.peng.tingshu.album.client.AlbumInfoFeignClient;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.model.album.BaseCategory3;
import com.peng.tingshu.model.search.AlbumInfoIndex;
import com.peng.tingshu.model.search.SuggestIndex;
import com.peng.tingshu.query.search.AlbumIndexQuery;
import com.peng.tingshu.search.service.SearchService;
import com.peng.tingshu.vo.search.AlbumInfoIndexVo;
import com.peng.tingshu.vo.search.SearchSuggestionVo;
import com.peng.tingshu.vo.search.AlbumSearchResponseVo;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.*;
import java.util.stream.Collectors;


@Slf4j
@Service
@SuppressWarnings({"unchecked", "rawtypes"})
public class SearchServiceImpl implements SearchService {

    @Autowired
    private AlbumInfoFeignClient albumInfoFeignClient;
    @Autowired
    private ElasticsearchClient elasticsearchClient;
    @org.springframework.beans.factory.annotation.Value("${app.search.suggest-read-index:suggestinfo_read}")
    private String suggestReadIndex;
    @org.springframework.beans.factory.annotation.Value("${app.search.exclude-labeled-demo:true}")
    private boolean excludeLabeledDemo;

    @SneakyThrows
    @Override
    public List<Map<String, Object>> channel(Long c1Id) {
        // 1.根据一级分类id 查询该一级分类下7个置顶的3集分类集合
        Result<List<BaseCategory3>> category3ListByC1Id = albumInfoFeignClient.getBaseCategory3ListByC1Id(c1Id);
        List<BaseCategory3> baseCategory3ListData = category3ListByC1Id.getData();
        if (CollectionUtils.isEmpty(baseCategory3ListData)) {
            throw new GuiguException(201, "远程调用分类信息失败");
        }

        // 2.将三级分类的id集合过滤并且转成FieldValue类型（Es在查询的时候要用到这个类型）
        List<FieldValue> c3IdsFieldValue = baseCategory3ListData.stream().map(baseCategory3 -> {
            return FieldValue.of(baseCategory3.getId());
        }).collect(Collectors.toList());

        // 3.在将三级分类集合转成一个Map
        Map<Long, BaseCategory3> c3IdAndBaseCategory3 = baseCategory3ListData.stream().collect(Collectors.toMap(BaseCategory3::getId, v -> v));

        // 4.构建dsl语句
        SearchRequest searchRequest = buildChannelDsl(c3IdsFieldValue);

        // 5.查询es
        SearchResponse<AlbumInfoIndex> response = elasticsearchClient.search(searchRequest, AlbumInfoIndex.class);

        // 6.解析es的返回数据
        List<Map<String, Object>> result = parseChannelData(response, c3IdAndBaseCategory3);

        return result;
    }
    private SearchRequest buildChannelDsl(List<FieldValue> c3IdsFieldValue) {

        // 1. 构建 SearchRequest.Builder 对象，用于逐步构建 SearchRequest
        SearchRequest.Builder builder = new SearchRequest.Builder();

        // 2. 配置搜索请求的各项参数
        builder
            // 指定要搜索的 Elasticsearch 索引名称为 "albuminfo"
            .index("albuminfo")
            // 构建查询条件
            .query(b -> b
                // 使用 terms 查询，匹配 category3Id 字段的值在 c3IdsFieldValue 列表中的文档
                .terms(tqb -> tqb
                    .field("category3Id")
                    .terms(tqfb -> tqfb
                        .value(c3IdsFieldValue))))
            // 构建聚合查询
            .aggregations("category3IdAgg", ab -> ab
                // 使用 terms 聚合，按 category3Id 字段进行分组
                .terms(tab -> tab
                    .field("category3Id")
                    // 设置聚合结果的数量为传入的三级分类 ID 列表的大小
                    .size(c3IdsFieldValue.size()))
                // 在 category3IdAgg 聚合的基础上，再进行子聚合
                .aggregations("topHitHotScoreAgg", sab -> sab
                    // 使用 topHits 聚合，获取每个分组下的文档
                    .topHits(thab -> thab
                        // 按 hotScore 字段进行降序排序
                        .sort(sob -> sob
                            .field(fsb -> fsb
                                .field("hotScore")
                                .order(SortOrder.Desc)))
                        // 每个分组下只取前 6 个文档
                        .size(6))));

        SearchRequest searchRequest = builder.build();
        log.debug("频道页查询已构建");

        return searchRequest;
    }
    private List<Map<String, Object>> parseChannelData(SearchResponse<AlbumInfoIndex> response, Map<Long, BaseCategory3> c3IdAndBaseCategory3) {

        ArrayList<Map<String, Object>> result = new ArrayList<>();

        // 1. 从搜索响应中获取名为 "category3IdAgg" 的聚合对象
        Aggregate category3IdAgg = response.aggregations().get("category3IdAgg");

        // 2. 将聚合对象转换为 LongTermsAggregate 类型，以便后续操作
        LongTermsAggregate longTermsAggregate = category3IdAgg.lterms();

        // 3. 获取父聚合的桶列表，每个桶代表一个三级分类
        List<LongTermsBucket> buckets = longTermsAggregate.buckets().array();

        // 遍历每个桶，处理每个三级分类的聚合结果
        for (LongTermsBucket bucket : buckets) {
            // 从当前桶中获取名为 "topHitHotScoreAgg" 的子聚合对象
            Aggregate topHitHotscoreAgg = bucket.aggregations().get("topHitHotScoreAgg");
            // 将子聚合对象转换为 TopHitsAggregate 类型，用于获取每个三级分类下的热门专辑
            TopHitsAggregate topHitsAggregate = topHitHotscoreAgg.topHits();
            // 用于存储当前三级分类下的热门专辑列表
            ArrayList<AlbumInfoIndex> albumInfoIndices = new ArrayList<>();
            // 遍历子聚合中的每个文档命中结果
            for (Hit<JsonData> hit : topHitsAggregate.hits().hits()) {
                // 获取文档的源数据
                JsonData source = hit.source();
                // 将源数据解析为 AlbumInfoIndex 对象
                // 注意：这里调用 source.toString() 可能会抛出 NullPointerException，需谨慎处理
                AlbumInfoIndex albumInfoIndex = JSONObject.parseObject(source.toString(), AlbumInfoIndex.class);
                // 将解析后的专辑信息添加到列表中
                albumInfoIndices.add(albumInfoIndex);
            }

            // 用于存储当前三级分类信息和对应热门专辑列表的映射
            HashMap<String, Object> map = new HashMap<>();
            // 获取当前桶对应的三级分类 ID
            long category3Id = bucket.key();
            // 将当前三级分类对象添加到映射中
            map.put("baseCategory3", c3IdAndBaseCategory3.get(category3Id));
            // 将当前三级分类下的热门专辑列表添加到映射中
            map.put("list", albumInfoIndices);
            result.add(map);
        }
        return result;
    }

    @SneakyThrows
    @Override
    public AlbumSearchResponseVo search(AlbumIndexQuery albumIndexQuery) {

        if (albumIndexQuery.getPageNo() == null || albumIndexQuery.getPageNo() < 1
                || albumIndexQuery.getPageSize() == null || albumIndexQuery.getPageSize() < 1
                || albumIndexQuery.getPageSize() > 100
                || (long) albumIndexQuery.getPageNo() * albumIndexQuery.getPageSize() > 10000
                || (StringUtils.hasText(albumIndexQuery.getOrder()) && !albumIndexQuery.getOrder().matches("[123]:(asc|desc)"))) {
            throw new GuiguException(400, "搜索分页或排序参数无效");
        }
        if (albumIndexQuery.getAttributeList() != null && (albumIndexQuery.getAttributeList().size() > 20
                || albumIndexQuery.getAttributeList().stream().anyMatch(attribute -> attribute == null || !attribute.matches("[0-9]+:[0-9]+")))) {
            throw new GuiguException(400, "搜索属性格式无效");
        }

        // 1.构建带条件的查询dsl语句
        SearchRequest searchRequest = buildSearchDsl(albumIndexQuery);

        // 2.开始查询es,得到响应对象
        SearchResponse<AlbumInfoIndex> response = elasticsearchClient.search(searchRequest, AlbumInfoIndex.class);

        // 3.解析从es中返回的数据，封装给前端
        AlbumSearchResponseVo albumSearchResponseVo = parseSearchData(response);
        albumSearchResponseVo.setPageSize(albumIndexQuery.getPageSize());
        albumSearchResponseVo.setPageNo(albumIndexQuery.getPageNo());
        Long total = albumSearchResponseVo.getTotal();
        Long totalPages = total % albumIndexQuery.getPageSize() == 0 ? total / albumIndexQuery.getPageSize() : total / albumIndexQuery.getPageSize() + 1;
        albumSearchResponseVo.setTotalPages(totalPages);  // 总页数
        // 4.返回数据给前端
        return albumSearchResponseVo;
    }
    private SearchRequest buildSearchDsl(AlbumIndexQuery albumIndexQuery) {
        // 1.构建最外层
        SearchRequest.Builder searchBuilder = new SearchRequest.Builder();

        // 2.构建bool的查询bool查询的
        BoolQuery.Builder boolQueryBuilder = new BoolQuery.Builder();

        // 3.用boolQueryBuilder进行查询（should以及must）

        // 3.1 判断关键字是否携带
        String keyword = albumIndexQuery.getKeyword();
        if (!StringUtils.isEmpty(keyword)) {
            boolQueryBuilder.should(qb -> qb.matchPhrasePrefix(mqb -> mqb.field("albumTitle").query(keyword).boost(14.0F)));
            boolQueryBuilder.should(qb -> qb.matchPhrase(mqb -> mqb.field("albumTitle").query(keyword).boost(6.0F)));
            boolQueryBuilder.should(qb -> qb.match(mqb -> mqb.field("albumTitle").query(keyword).boost(2.0F)));
            boolQueryBuilder.should(qb -> qb.match(mqb -> mqb.field("albumIntro").query(keyword)));
            boolQueryBuilder.should(qb -> qb.match(mqb -> mqb.field("announcerName").query(keyword)));
            boolQueryBuilder.minimumShouldMatch("1");
        }

        // 3.2 判断分类id
        // a)一级分类id是否为空
        Long category1Id = albumIndexQuery.getCategory1Id();
        if (category1Id != null) {
            boolQueryBuilder.must(qb -> qb.term(tqb -> tqb.field("category1Id").value(category1Id)));
        }
        // a)二级分类id是否为空
        Long category2Id = albumIndexQuery.getCategory2Id();
        if (category2Id != null) {
            boolQueryBuilder.must(qb -> qb.term(tqb -> tqb.field("category2Id").value(category2Id)));
        }
        // a)三级分类id是否为空
        Long category3Id = albumIndexQuery.getCategory3Id();
        if (category3Id != null) {
            boolQueryBuilder.must(qb -> qb.term(tqb -> tqb.field("category3Id").value(category3Id)));
        }

        // 3.3 判断标签是否携带了
        // String:"1:2" "2:4"
        List<String> attributeList = albumIndexQuery.getAttributeList();
        if (!CollectionUtils.isEmpty(attributeList)) {
            for (String attrAndValueId : attributeList) {
                String[] split = attrAndValueId.split(":");
                String attrId = split[0]; // 属性id
                String valueId = split[1]; // 属性值id获取到了
                // 创建NestedQueryBuilder对象
                NestedQuery.Builder builder = new NestedQuery.Builder();
                builder.path("attributeValueIndexList")
                        .query(qb -> qb
                                .bool(bqb -> bqb
                                        .must(mqb -> mqb
                                                .term(tqb -> tqb
                                                        .field("attributeValueIndexList.attributeId")
                                                        .value(attrId)))
                                        .must(mqb -> mqb
                                                .term(tqb -> tqb
                                                        .field("attributeValueIndexList.valueId")
                                                        .value(valueId)))));
                // 得到NestedQuery对象
                NestedQuery nestedQuery = builder.build();
                boolQueryBuilder.must(qb -> qb.nested(nestedQuery));
            }
        }

        // 得到boolQuery对象
        BoolQuery boolQuery = boolQueryBuilder.build();
        // boolQuery得到Query对象
        Query query = boolQuery._toQuery();

        searchBuilder.index("albuminfo").query(query).trackTotalHits(total -> total.enabled(true));

        //============================基本条件的dsl语句编写完毕===============================

        // 3.4 判断分页
        Integer pageNo = albumIndexQuery.getPageNo();
        Integer pageSize = albumIndexQuery.getPageSize();
        Integer from = (pageNo - 1) * pageSize;
        searchBuilder.from(from).size(pageSize);

        // 3.5 判断排序  (1:desc[asc]) (2:desc[asc])  (3:desc[asc])
        String order = albumIndexQuery.getOrder();

        // 先按匹配度(_score)降序排序
        if (!StringUtils.hasText(order) && StringUtils.hasText(keyword)) {
            searchBuilder.sort(sob -> sob.score(sfsb -> sfsb.order(SortOrder.Desc)));
        }

        if (!StringUtils.isEmpty(order)) {
            String[] split = order.split(":");
            String orderDimension = split[0]; // 维度
            String rule = split[1]; // 规则
            SortOrder sortOrder = rule.equals("desc") ? SortOrder.Desc : SortOrder.Asc;
            switch (orderDimension) {
                case "1":
                    // 处理热度值
                    searchBuilder.sort(sob -> sob.field(fsb -> fsb.field("hotScore").order(sortOrder)));
                    break;
                case "2":
                    // 处理购买量
                    searchBuilder.sort(sob -> sob.field(fsb -> fsb.field("buyStatNum").order(sortOrder)));
                    break;
                case "3":
                    searchBuilder.sort(sob -> sob.field(fsb -> fsb.field("createTime").order(sortOrder)));
                    // 处理发布时间
            }
        } else {  // 默认热度值降序排序
            searchBuilder.sort(sob -> sob.field(fsb -> fsb.field("hotScore").order(SortOrder.Desc)));
        }
        searchBuilder.sort(sort -> sort.field(field -> field.field("id").order(SortOrder.Asc)));

        // 3.6 组合高亮
        searchBuilder.highlight(hb -> hb.fields("albumTitle", hfb -> hfb.preTags("<font style='color:red'>").postTags("</font>")));

        // 4.返回SearchRequest对象
        SearchRequest searchRequest = searchBuilder.build();
        log.debug("专辑搜索查询已构建");
        return searchRequest;
    }
    private AlbumSearchResponseVo parseSearchData(SearchResponse<AlbumInfoIndex> response) {

        AlbumSearchResponseVo albumSearchResponseVo = new AlbumSearchResponseVo();

        TotalHits totalHits = response.hits().total();
        long value = totalHits.value();
        albumSearchResponseVo.setTotal(value); // 总专辑数

        List<AlbumInfoIndexVo> albumInfoIndexVoList = response.hits().hits().stream().map(albumInfoIndexHit -> {

            AlbumInfoIndexVo albumInfoIndexVo = new AlbumInfoIndexVo();
            AlbumInfoIndex albumInfoIndex = albumInfoIndexHit.source();
            BeanUtils.copyProperties(albumInfoIndex, albumInfoIndexVo);
            // 处理高亮
            Map<String, List<String>> highlight = albumInfoIndexHit.highlight();
            List<String> albumTitle = highlight.get("albumTitle");
            if (!CollectionUtils.isEmpty(albumTitle)) {
                String highlightAlbumTitle = albumTitle.get(0);
                albumInfoIndexVo.setAlbumTitle(highlightAlbumTitle); // 处理高亮
            }
            return albumInfoIndexVo;
        }).collect(Collectors.toList());

        albumSearchResponseVo.setList(albumInfoIndexVoList);   // 专辑集合
        return albumSearchResponseVo;
    }

    @SneakyThrows
    @Override
    public List<SearchSuggestionVo> completeSuggest(String input) {
        String keyword = normalizeSuggestInput(input);
        if (keyword.isBlank()) return List.of();

        SearchResponse<SuggestIndex> response = elasticsearchClient.search(sb -> sb
                .index(suggestReadIndex).size(50)
                .trackScores(true)
                .query(qb -> qb.bool(b -> b
                        .should(s -> s.prefix(p -> p.field("titleNormalized").value(keyword.toLowerCase(Locale.ROOT)).boost(16.0f)))
                        .should(s -> s.prefix(p -> p.field("title").value(keyword).boost(12.0f)))
                        .should(s -> s.matchPhrase(m -> m.field("title").query(keyword).boost(10.0f)))
                        .should(s -> s.match(m -> m.field("title").query(keyword).operator(co.elastic.clients.elasticsearch._types.query_dsl.Operator.Or).boost(4.0f)))
                        .should(s -> s.match(m -> m.field("subtitle").query(keyword).boost(2.0f)))
                        .minimumShouldMatch("1")))
                .highlight(highlight -> highlight.fields("title", field -> field.numberOfFragments(0)
                        .preTags("<mark>").postTags("</mark>")))
                .sort(s -> s.score(sc -> sc.order(SortOrder.Desc)))
                .sort(s -> s.field(f -> f.field("refId").order(SortOrder.Asc))), SuggestIndex.class);

        LinkedHashMap<SuggestionKey, RankedSuggestion> ranked = new LinkedHashMap<>();
        for (Hit<SuggestIndex> hit : response.hits().hits()) {
            if (isLabeledDemo(hit.source())) continue;
            SearchSuggestionVo suggestion = toSuggestion(hit.source());
            if (suggestion == null) continue;
            var fragments = hit.highlight().get("title");
            if (fragments != null && !fragments.isEmpty()) suggestion.setHighlight(fragments.get(0));
            double score = hit.score() == null ? 0D : hit.score();
            ranked.merge(new SuggestionKey(suggestion.getType(), suggestion.getId()),
                    new RankedSuggestion(suggestion, score, matchCoverage(keyword, suggestion)),
                    (left, right) -> left.betterThan(right) ? left : right);
        }
        return groupSuggestions(ranked.values().stream()
                .sorted(Comparator.comparing(RankedSuggestion::coverage).reversed()
                        .thenComparing(Comparator.comparing(RankedSuggestion::score).reversed())
                        .thenComparing(v -> v.value().getTitle(), String.CASE_INSENSITIVE_ORDER))
                .map(RankedSuggestion::value).toList());
    }

    private boolean isLabeledDemo(SuggestIndex suggestion) {
        if (!excludeLabeledDemo || suggestion == null) return false;
        return startsWithDemoLabel(suggestion.getTitle()) || startsWithDemoLabel(suggestion.getSubtitle());
    }

    private boolean startsWithDemoLabel(String value) {
        return value != null && (value.startsWith("演示·") || value.startsWith("演示片段"));
    }

    private String normalizeSuggestInput(String input) {
        if (input == null) return "";
        return java.text.Normalizer.normalize(input, java.text.Normalizer.Form.NFKC)
                .replaceAll("[\\p{Punct}\\p{IsPunctuation}\\s]+", "")
                .trim();
    }

    private int matchCoverage(String keyword, SearchSuggestionVo suggestion) {
        String title = normalizeSuggestInput(suggestion.getTitle());
        if (title.equalsIgnoreCase(keyword)) return 3;
        if (title.startsWith(keyword)) return 2;
        if (title.contains(keyword)) return 1;
        return 0;
    }

    private record RankedSuggestion(SearchSuggestionVo value, double score, int coverage) {
        private boolean betterThan(RankedSuggestion other) {
            return score > other.score || (score == other.score && coverage >= other.coverage);
        }
    }
    private SearchRequest buildCompletionDsl(String input) {

        // 1.创建SearchRequestBuilder对象
        SearchRequest.Builder searchRequestBuilder = new SearchRequest.Builder();

        // 2.创建SuggesterBuilder对象
        Suggester.Builder suggesterBuilder = new Suggester.Builder();

        // 3. 拼接提示词的dsl
        suggesterBuilder
                .suggesters("suggestionKeyword", fsb -> fsb
                        .prefix(input)
                        .completion(csb -> csb.field("keyword")))

                .suggesters("suggestionKeywordPinyin", fsb -> fsb
                        .prefix(input)
                        .completion(csb -> csb.field("keywordPinyin")))

                .suggesters("suggestionKeywordSequence", fsb -> fsb
                        .prefix(input)
                        .completion(csb -> csb.field("keywordSequence")));

        // 4.得到suggester
        Suggester suggester = suggesterBuilder.build();

        SearchRequest searchRequest = searchRequestBuilder.index(suggestReadIndex).suggest(suggester).build();

        log.debug("搜索建议查询已构建");

        return searchRequest;

    }
    private record SuggestionKey(String type, Long id) {}

    private LinkedHashMap<SuggestionKey, SearchSuggestionVo> parseCompletionData(SearchResponse<SuggestIndex> response) {
        LinkedHashMap<SuggestionKey, SearchSuggestionVo> result = new LinkedHashMap<>();
        Map<String, List<Suggestion<SuggestIndex>>> map = response.suggest();
        for (List<Suggestion<SuggestIndex>> suggestions : map.values()) {
            for (Suggestion<SuggestIndex> suggestion : suggestions) {
                for (CompletionSuggestOption<SuggestIndex> option : suggestion.completion().options()) {
                    SearchSuggestionVo item = toSuggestion(option.source());
                    if (item != null) result.put(new SuggestionKey(item.getType(), item.getId()), item);
                }
            }
        }
        return result;
    }
    private SearchSuggestionVo toSuggestion(SuggestIndex suggestIndex) {
        if (suggestIndex == null || suggestIndex.getTitle() == null || suggestIndex.getRefId() == null
                || suggestIndex.getType() == null) return null;
        SearchSuggestionVo vo = new SearchSuggestionVo();
        vo.setType(suggestIndex.getType());
        vo.setTitle(suggestIndex.getTitle());
        vo.setId(suggestIndex.getRefId());
        vo.setAlbumId(suggestIndex.getAlbumId());
        vo.setSubtitle(suggestIndex.getSubtitle());
        vo.setCoverUrl(suggestIndex.getCoverUrl());
        vo.setHighlight(suggestIndex.getTitle());
        return vo;
    }
    private List<SearchSuggestionVo> groupSuggestions(Collection<SearchSuggestionVo> suggestions) {
        List<SearchSuggestionVo> result = new ArrayList<>();
        result.addAll(suggestions.stream().filter(v -> "album".equals(v.getType())).limit(4).toList());
        result.addAll(suggestions.stream().filter(v -> "track".equals(v.getType())).limit(4).toList());
        result.addAll(suggestions.stream().filter(v -> "creator".equals(v.getType())).limit(3).toList());
        return result;
    }
}
