package com.peng.tingshu.user.service;

import com.peng.tingshu.vo.user.UserListenProcessVo;

import java.math.BigDecimal;
import java.util.Map;

public interface UserListenProcessService {

    BigDecimal getTrackBreakSecond(Long trackId);

    Map<Object, Object> getTrackProgress(Long trackId);

    void updateListenProcess(UserListenProcessVo userListenProcessVo);

    Map<Object, Object> getLatelyTrack();
}
