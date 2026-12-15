package com.peng.tingshu.ai.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.peng.tingshu.ai.client.ChatClient;
import com.peng.tingshu.vo.album.TranscriptCue;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AudioClaimVerifierTest {
    private final ObjectMapper json = new ObjectMapper();
    private final List<TranscriptCue> evidence = List.of(
            new TranscriptCue(1000, 2000, "合成场景中，纸船停在蓝色港湾。"),
            new TranscriptCue(3000, 4000, "远处的钟声响了两次。"));

    @Test
    void bindsEachClaimToItsOwnCitedEvidenceAndKeepsUnsupportedDecision() {
        var chat = mock(ChatClient.class);
        when(chat.verifyClaims(anyString(), anyString())).thenReturn("""
                {"claims":[
                  {"id":1,"supported":true,"reasons":[]},
                  {"id":2,"supported":false,"reasons":["unsupported_person"]}
                ]}
                """);

        var decisions = AudioClaimVerifier.verify(
                "纸船停在蓝色港湾。【1】\n一位船长敲了两次钟。【2】", evidence, chat, json);

        assertEquals(2, decisions.size());
        assertEquals(new AudioClaimVerifier.ClaimDecision(1, true, List.of(1), List.of()), decisions.get(0));
        assertEquals(new AudioClaimVerifier.ClaimDecision(2, false, List.of(2), List.of("unsupported_person")), decisions.get(1));
    }

    @Test
    void rejectsUnknownCitationBeforeCallingVerifier() {
        var chat = mock(ChatClient.class);

        assertThrows(AudioClaimVerifier.VerificationFailure.class,
                () -> AudioClaimVerifier.verify("不存在的事实。【3】", evidence, chat, json));

        verify(chat, never()).verifyClaims(anyString(), anyString());
    }

    @Test
    void rejectsVerifierSchemaThatDoesNotMatchClaimCount() {
        var chat = mock(ChatClient.class);
        when(chat.verifyClaims(anyString(), anyString())).thenReturn(
                "{\"claims\":[{\"id\":1,\"supported\":true,\"reasons\":[]}]}");

        var failure = assertThrows(AudioClaimVerifier.VerificationFailure.class,
                () -> AudioClaimVerifier.verify(
                        "纸船停在蓝色港湾。【1】\n远处的钟声响了两次。【2】", evidence, chat, json));

        assertEquals("verifier_schema_mismatch", failure.reason());
    }
}
