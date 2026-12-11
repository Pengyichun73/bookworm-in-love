package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.vo.ChatResponse;

import java.util.List;
import java.util.stream.Collectors;

final class AnswerComposition {
    private AnswerComposition() { }

    static ChatResponse combine(List<ChatResponse> answers) {
        ChatResponse response = new ChatResponse();
        response.setAnswer(answers.stream().map(ChatResponse::getAnswer).collect(Collectors.joining("\n\n")));
        response.setAnswerMode(answers.stream().anyMatch(answer -> "knowledge".equals(answer.getAnswerMode())) ? "knowledge" : "business");
        response.setRetrievalMode(answers.stream().anyMatch(answer -> "keyword".equals(answer.getRetrievalMode())) ? "keyword" : "business");
        response.setQueryStatus(answers.stream().allMatch(answer -> "ok".equals(answer.getQueryStatus())) ? "ok"
                : answers.stream().allMatch(answer -> "unavailable".equals(answer.getQueryStatus())) ? "unavailable"
                : answers.stream().allMatch(answer -> "empty".equals(answer.getQueryStatus())) ? "empty" : "clarification");
        response.setCitations(answers.stream().flatMap(answer -> answer.getCitations().stream()).toList());
        response.setBusinessEvidence(answers.stream().flatMap(answer -> answer.getBusinessEvidence().stream()).distinct().toList());
        response.setToolsUsed(answers.stream().flatMap(answer -> answer.getToolsUsed().stream()).distinct().toList());
        var rankings = answers.stream().map(ChatResponse::getRanking).filter(java.util.Objects::nonNull).toList();
        if (rankings.size() == 1) response.setRanking(rankings.get(0));
        return response;
    }
}
