package com.peng.tingshu.user.api;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.peng.tingshu.common.login.annotation.TingshuLogin;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.result.ResultCodeEnum;
import com.peng.tingshu.user.service.UserInfoService;
import com.peng.tingshu.vo.user.UserCollectVo;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "用户管理接口")
@RestController
@RequestMapping("api/user/userInfo")
@SuppressWarnings({"unchecked", "rawtypes"})
public class UserInfoApiController {

    @Autowired
    private UserInfoService userInfoService;

    @GetMapping("/findUserSubscribePage/{pn}/{pz}")
    public Result findUserSubscribePage(@PathVariable(value = "pn") Long pn,
                                        @PathVariable(value = "pz") Long pz) {

        return Result.build(null, ResultCodeEnum.LOGIN_AUTH);
//        return Result.ok();
    }


    // Request URL: http://192.168.200.1:8500/api/user/userInfo/collect/36362

    @GetMapping("/collect/{trackId}")
    @Operation(summary = "收藏与取消收藏声音")
    @TingshuLogin
    public Result collect(@PathVariable(value = "trackId") Long trackId) {

        Boolean flag = userInfoService.collect(trackId);
        return Result.ok(flag);

    }

    //http://localhost:8500/api/user/userInfo/isCollect/51945
    @GetMapping("/isCollect/{trackId}")
    @Operation(summary = "是否收藏声音")
    @TingshuLogin
    public Result isCollect(@PathVariable(value = "trackId") Long trackId) {

        Boolean flag = userInfoService.isCollect(trackId);
        return Result.ok(flag);

    }


    // 用户是否订阅过专辑
    // Request URL: http://192.168.200.1:8500/api/user/userInfo/isSubscribe/1598
    @GetMapping("/isSubscribe/{albumId}")
    @Operation(summary = "是否订阅过专辑")
    @TingshuLogin
    public Result isSubscribe(@PathVariable(value = "albumId") Long albumId) {

        Boolean flag = userInfoService.isSubscribe(albumId);
        return Result.ok(flag);
    }

    //http://localhost:8500/api/user/userInfo/findUserCollectPage/1/10
    @GetMapping("/findUserCollectPage/{page}/{limit}")
    @Operation(summary = "获取用户收藏的声音列表")
    @TingshuLogin

    public Result findUserCollectPage(@PathVariable Long page,
                                      @PathVariable Long limit) {
        // 1.构建分页对象(对返回给前端的数据进行分页)
        IPage<UserCollectVo> pageParam = new Page<>(page, limit);
        pageParam = userInfoService.findUserCollectPage(pageParam);
        return Result.ok(pageParam);
    }

}

