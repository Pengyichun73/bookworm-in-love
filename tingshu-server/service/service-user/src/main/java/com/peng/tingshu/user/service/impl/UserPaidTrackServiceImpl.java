package com.peng.tingshu.user.service.impl;

import com.peng.tingshu.model.user.UserPaidTrack;
import com.peng.tingshu.user.mapper.UserPaidAlbumMapper;
import com.peng.tingshu.user.mapper.UserPaidTrackMapper;
import com.peng.tingshu.user.service.UserPaidTrackService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
@SuppressWarnings({"unchecked", "rawtypes"})
public class UserPaidTrackServiceImpl extends ServiceImpl<UserPaidTrackMapper, UserPaidTrack> implements UserPaidTrackService {

	@Autowired
	private UserPaidAlbumMapper userPaidAlbumMapper;

}
