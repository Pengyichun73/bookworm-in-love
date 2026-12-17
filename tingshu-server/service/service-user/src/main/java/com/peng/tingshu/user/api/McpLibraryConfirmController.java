package com.peng.tingshu.user.api;

import com.peng.tingshu.common.login.annotation.TingshuLogin;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.util.AuthContextHolder;
import com.peng.tingshu.user.service.McpPersonalFacade;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/user/mcp/confirm")
public class McpLibraryConfirmController {
    private final McpPersonalFacade personal;

    public McpLibraryConfirmController(McpPersonalFacade personal) { this.personal = personal; }

    @GetMapping("/{previewId}")
    @TingshuLogin
    public Result<?> view(@PathVariable String previewId) {
        return Result.ok(personal.viewLibraryChange(AuthContextHolder.getUserId(), previewId));
    }

    @PostMapping("/{previewId}")
    @TingshuLogin
    public Result<?> approve(@PathVariable String previewId) {
        return Result.ok(personal.approveAndApplyLibraryChange(AuthContextHolder.getUserId(), previewId));
    }
}
