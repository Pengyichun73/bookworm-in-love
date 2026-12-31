package com.peng.tingshu.album.api;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.peng.tingshu.album.mapper.TrackInfoMapper;
import com.peng.tingshu.album.service.TrackInfoService;
import com.peng.tingshu.album.service.TrackUploadRequestService;
import com.peng.tingshu.album.service.ContentPermissionService;
import com.peng.tingshu.model.album.TrackInfo;
import com.peng.tingshu.common.login.annotation.TingshuLogin;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.trace.AuditLog;
import com.peng.tingshu.common.util.AuthContextHolder;
import com.peng.tingshu.query.album.AlbumInfoQuery;
import com.peng.tingshu.query.album.TrackInfoQuery;
import com.peng.tingshu.vo.album.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

@Tag(name = "声音管理")
@RestController
@RequestMapping("api/album/trackInfo")
@SuppressWarnings({"unchecked", "rawtypes"})
public class TrackInfoApiController {

	@Autowired
	private TrackInfoService trackInfoService;
	@Autowired
	private TrackUploadRequestService uploadRequests;
    @Autowired
    private TrackInfoMapper trackInfoMapper;
	@Autowired
	private ContentPermissionService contentPermissionService;
	@Autowired
	private com.peng.tingshu.album.service.PlaybackService playbackService;
	@Autowired
	private com.peng.tingshu.album.service.TrackDetailService trackDetailService;

	@GetMapping("/detail/{trackId}")
	@TingshuLogin(required = false)
	public Result<TrackDetailVo> detail(@PathVariable Long trackId) {
		return Result.ok(trackDetailService.detail(trackId));
	}

	@GetMapping("/play/{trackId}")
	@TingshuLogin(required = false)
	public Result<Map<String, Object>> play(@PathVariable Long trackId) {
		return Result.ok(playbackService.resolve(trackId));
	}

	//	http://localhost:8500/api/album/trackInfo/uploadTrack
	// 将本地的声音存放到腾讯云vod中
	@PostMapping("/uploadTrack")
	@TingshuLogin
	@Operation(summary = "上传声音")
	@AuditLog(action = "TRACK_UPLOAD", resourceType = "track")
	public Result uploadTrack(MultipartFile file, @RequestParam(required = false) String requestId) {
		// 文件在vod中的id mediaFileId
		// 文件在vod中的地址 mediaUrl
		Map<String, Object> map = trackInfoService.uploadTrack(file, requestId);
		return Result.ok(map);
	}

	@GetMapping("/uploadResult")
	@TingshuLogin
	@Operation(summary = "核对本人原上传请求或媒体编号对应的声音")
	public Result<Map<String, Object>> uploadResult(@RequestParam(required = false) String requestId,
			@RequestParam(required = false) String mediaFileId, jakarta.servlet.http.HttpServletResponse response) {
		response.setHeader("Cache-Control", "private, no-store");
		return Result.ok(uploadRequests.result(requestId, mediaFileId));
	}

	// Request URL: http://192.168.200.1:8500/api/album/trackInfo/saveTrackInfo
	@PostMapping("/saveTrackInfo")
	@TingshuLogin
	@Operation(summary = "保存声音")
	@AuditLog(action = "TRACK_CREATE", resourceType = "track", resourceId = "#result.data")
	public Result saveTrackInfo(@jakarta.validation.Valid @RequestBody TrackInfoVo trackInfoVo) {
		return Result.ok(trackInfoService.saveTrackInfo(trackInfoVo));
	}

	//http://localhost:8500/api/album/trackInfo/findUserTrackPage/1/10
	@PostMapping("/findUserTrackPage/{page}/{limit}")
	@TingshuLogin
	@Operation(summary = "获取用户创作的声音列表")
	public Result findUserTrackPage(@PathVariable Long page,
									@PathVariable Long limit,
									@RequestBody TrackInfoQuery trackInfoQuery) {
		// 1.构建分页对象(对返回给前端的数据进行分页)
		IPage<TrackListVo> pageParam = new Page<>(page, limit);

		trackInfoQuery.setUserId(AuthContextHolder.getUserId());
		// 2.将分页对象传进去(未来自动给Page对象的records属性赋值：list)
		pageParam = trackInfoService.findUserTrackPage(pageParam, trackInfoQuery);

		// 3.将分页对象返回出去
		return Result.ok(pageParam);
	}

	//http://localhost:8500/api/album/trackInfo/getTrackInfo/51943
	@GetMapping("/getTrackInfo/{trackId}")
	@TingshuLogin
	@Operation(summary = "根据声音id查询声音对象")
	public Result getTrackInfo(@PathVariable(value = "trackId") Long trackId) {
		TrackInfo track = trackInfoService.getById(trackId);
		if (track == null) { throw new com.peng.tingshu.common.execption.GuiguException(404, "声音不存在"); }
		contentPermissionService.requireOwnerOrAdmin(track.getUserId());
		return Result.ok(track);
	}

	//http://localhost:8500/api/album/trackInfo/updateTrackInfo/51943
	@PutMapping("/{trackId}/canvas")
	@TingshuLogin
	@Operation(summary = "仅更新声音 Canvas")
	@AuditLog(action = "TRACK_CANVAS_UPDATE", resourceType = "track", resourceId = "#p0")
	public Result updateCanvas(@PathVariable Long trackId, @RequestBody TrackInfoVo request) {
		trackInfoService.updateCanvas(trackId, request);
		return Result.ok();
	}

	@PutMapping("/updateTrackInfo/{trackId}")
	@TingshuLogin
	@Operation(summary = "修改声音")
	@AuditLog(action = "TRACK_UPDATE", resourceType = "track", resourceId = "#p0")
	public Result updateTrackInfo(@PathVariable(value = "trackId") Long trackId,
								  @RequestBody TrackInfoVo trackInfoVo) {
		trackInfoService.updateTrackInfo(trackId, trackInfoVo);
		return Result.ok();
	}

	//http://localhost:8500/api/album/trackInfo/removeTrackInfo/51943
	@DeleteMapping("/removeTrackInfo/{trackId}")
	@Operation(summary = "根据声音id删除声音")
	@TingshuLogin
	@AuditLog(action = "TRACK_REMOVE", resourceType = "track", resourceId = "#p0")
	public Result removeTrackInfo(@PathVariable(value = "trackId") Long trackId) {
		trackInfoService.removeTrackInfo(trackId);
		return Result.ok();
	}

	//http://localhost:8500/api/album/trackInfo/findAlbumTrackPage/936/1/10
	@GetMapping("/findAlbumTrackPage/{albumId}/{page}/{limit}")
	@Operation(summary = "根据专辑id获取专辑中的声音列表")
	@TingshuLogin(required = false)
	public Result findAlbumTrackPage(@PathVariable(value = "albumId") Long albumId,
									 @PathVariable(value = "page") Long page,
									 @PathVariable(value = "limit") Long limit) {
		IPage<AlbumTrackListVo> pageParam = new Page<>(page, limit);
		pageParam = trackInfoService.findAlbumTrackPage(pageParam, albumId);
		return Result.ok(pageParam);
	}

	//http://localhost:8500/api/album/trackInfo/getTrackStatVo/51945
	@GetMapping("/getTrackStatVo/{trackId}")
	@Operation(summary = "根据声音id获取声音统计信息")
	public Result getTrackStatVo(@PathVariable(value = "trackId") Long trackId) {

		TrackStatVo trackStatVo = trackInfoService.getTrackStatVo(trackId);
		return Result.ok(trackStatVo);
	}

	// Request URL: http://192.168.200.1:8500/api/album/trackInfo/findUserTrackPaidList/48241

	@Operation(summary = "分集展示要买的声音列表")
	@TingshuLogin
	@GetMapping("/findUserTrackPaidList/{currentTrackId}")
	public Result findUserTrackPaidList(@PathVariable(value = "currentTrackId") Long currentTrackId) {

		List<Map<String, Object>> mapList = trackInfoService.findUserTrackPaidList(currentTrackId);
		return Result.ok(mapList);

	}
}

