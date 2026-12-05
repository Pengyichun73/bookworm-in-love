package com.peng.tingshu.user.api;

import com.peng.tingshu.common.login.annotation.TingshuLogin;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.util.AuthContextHolder;
import com.peng.tingshu.user.service.PersonalProfileService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.PathVariable;

@RestController
@RequestMapping("/api/user/profile")
public class PersonalProfileApiController {
    private final PersonalProfileService profiles;

    public PersonalProfileApiController(PersonalProfileService profiles) {
        this.profiles = profiles;
    }

    @GetMapping("/overview")
    @TingshuLogin
    public Result<PersonalProfileService.Overview> overview() {
        return Result.ok(profiles.overview(AuthContextHolder.getUserId()));
    }

    @GetMapping("/listens/{page}/{size}")
    @TingshuLogin
    public Result<PersonalProfileService.ListenPage> listens(@PathVariable int page, @PathVariable int size) {
        return Result.ok(profiles.listens(AuthContextHolder.getUserId(), page, size));
    }
}
