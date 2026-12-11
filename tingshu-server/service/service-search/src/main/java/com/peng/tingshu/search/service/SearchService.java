package com.peng.tingshu.search.service;

import com.peng.tingshu.query.search.AlbumIndexQuery;
import com.peng.tingshu.vo.search.AlbumSearchResponseVo;
import com.peng.tingshu.vo.search.SearchSuggestionVo;

import java.util.List;
import java.util.Map;
import java.util.List;

public interface SearchService {


    List<Map<String, Object>> channel(Long c1Id);

    AlbumSearchResponseVo search(AlbumIndexQuery albumIndexQuery);

    List<SearchSuggestionVo> completeSuggest(String input);
}
