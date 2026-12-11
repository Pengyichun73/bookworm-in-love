package com.peng.tingshu.vo.search;

import lombok.Data;

@Data
public class SearchSuggestionVo {
    private String type;
    private String title;
    private Long id;
    private Long albumId;
    private String subtitle;
    private String coverUrl;
    private String highlight;
}
