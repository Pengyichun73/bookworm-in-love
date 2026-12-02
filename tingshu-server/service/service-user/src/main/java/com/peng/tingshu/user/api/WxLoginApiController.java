package com.peng.tingshu.user.api;

import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.login.annotation.TingshuLogin;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.result.ResultCodeEnum;
import com.peng.tingshu.common.util.AuthContextHolder;
import com.peng.tingshu.model.user.UserInfo;
import com.peng.tingshu.user.service.UserInfoService;
import com.peng.tingshu.vo.user.UserInfoVo;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@Tag(name = "微信授权登录接口")
@RestController
@RequestMapping("/api/user/wxLogin")
@Slf4j
public class WxLoginApiController {

    @Autowired
    private UserInfoService userInfoService;

    //http://localhost:8500/api/user/wxLogin/wxLogin/0e1tR60w3T6e253e5Q1w3bJtSo2tR60j
    @GetMapping("/wxLogin/{code}")
    @Operation(summary = "微信授权登录")
    @com.peng.tingshu.common.trace.AuditLog(action = "USER_LOGIN", resourceType = "user")
    public Result wxLogin(@PathVariable(value = "code") String code) {

        Map<String, Object> map = userInfoService.wxLogin(code);
        return Result.ok(map);
    }

    //http://localhost:8500/api/user/wxLogin/getUserInfo}
    @GetMapping("/getUserInfo")
    @Operation(summary = "获取用户信息")
    @TingshuLogin
    public Result getUserInfo() {
        //从ThreadLocal线程池中获取UserId
        Long userId = AuthContextHolder.getUserId();

        UserInfo userInfo = userInfoService.getById(userId);
        if (userInfo == null) {
            throw new GuiguException(201, "该用户不存在");
        }
        UserInfoVo userInfoVo = new UserInfoVo();
        BeanUtils.copyProperties(userInfo, userInfoVo);
        return Result.ok(userInfoVo);
    }

    @GetMapping("/refreshToken/getNewAccessToken")
    @Operation(summary = "获取新令牌")
    public Result getNewAccessToken() {
        Map<String, Object> map = userInfoService.getNewAccessToken();
        String flag = (String) map.get("1");
        if (map != null && flag.equals("v")) {
            return Result.build(null, ResultCodeEnum.LOGIN_AUTH);
        }
        return Result.ok(map);
    }

    // Request URL: http://localhost:8500/api/user/wxLogin/updateUser
    @PostMapping("/updateUser")
    @Operation(summary = "更新用户信息")
    @TingshuLogin
    @com.peng.tingshu.common.trace.AuditLog(action = "USER_UPDATE", resourceType = "user")
    public Result updateUser(@RequestBody UserInfoVo userInfoVo) {

        boolean update = userInfoService.updateUser(userInfoVo);
        return Result.ok("更新成功");
    }
}
