package com.peng.tingshu.ai.service;

/**
 * 单轮问题的主意图，按声明顺序即为路由优先级（越靠前越精确）。
 */
public enum QuestionIntent {
    /** 公开曲库：歌名署名、歌词出处、歌手曲目数。 */
    SONG,
    /** 请求显式携带分析模式或防剧透上限的字幕分析。 */
    AUDIO_ANALYSIS,
    /** 公开创作者资料与统计。 */
    CREATOR,
    /** 累计指标榜单。 */
    RANKING,
    /** 公开 FAQ 规则直答。 */
    FAQ,
    /** 未显式携带分析参数的字幕内容问答。 */
    AUDIO_CONTENT,
    /** 兜底：实时公开目录，未命中时进入知识检索。 */
    CATALOG_OR_KNOWLEDGE
}
