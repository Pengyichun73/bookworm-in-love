package com.peng.tingshu.search.api;

import com.peng.tingshu.common.constant.RedisConstant;
import com.peng.tingshu.common.login.annotation.TingshuLogin;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.query.search.AlbumIndexQuery;
import com.peng.tingshu.search.service.ItemService;
import com.peng.tingshu.search.service.SearchService;
import com.peng.tingshu.vo.search.AlbumInfoIndexVo;
import com.peng.tingshu.vo.search.AlbumSearchResponseVo;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.peng.cache.annotation.PengCacheable;
import org.peng.cache.service.CacheOpsService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.Set;

@Slf4j
@Tag(name = "专辑详情管理")
@RestController
@RequestMapping("api/search/albumInfo")
@SuppressWarnings({"unchecked", "rawtypes"})
public class itemApiController {

	@Autowired
	private ItemService itemService;
	@Autowired
	private SearchService searchService;
	@Autowired
	private com.peng.tingshu.user.client.UserInfoFeignClient userInfoFeignClient;
	@Autowired
	private com.peng.tingshu.album.client.AlbumInfoFeignClient albumInfoFeignClient;

	private void requireAdmin() {
		Result<Boolean> result = userInfoFeignClient.isContentAdmin(com.peng.tingshu.common.util.AuthContextHolder.getUserId());
		if (result == null || !Integer.valueOf(200).equals(result.getCode())) {
			throw new com.peng.tingshu.common.execption.GuiguException(503, "权限校验服务暂不可用");
		}
		if (!Boolean.TRUE.equals(result.getData())) {
			throw new com.peng.tingshu.common.execption.GuiguException(403, "需要超级管理员权限");
		}
	}

	//专辑的上架（es中）
	@PostMapping("/albumOnSale/{albumId}")
	@TingshuLogin
	@Operation(summary = "专辑上架")
	public Result albumOnSale(@PathVariable(value = "albumId") Long albumId) {
		requireAdmin();
		itemService.albumOnSale(albumId);
		return Result.ok();
	}

	@DeleteMapping("/albumOffSale/{albumId}")
	@TingshuLogin
	@Operation(summary = "专辑的下架")
	public Result albumOffSale(@PathVariable(value = "albumId") Long albumId) {
		requireAdmin();
		itemService.albumOffSale(albumId);
		return Result.ok();
	}

	/**
	 * 批量上架专辑到es中
	 * TODO(定时从数据库中将所有的专辑查询到 然后同步给es)
	 */

	@PostMapping("/batchAlbumOnSale")
	@TingshuLogin
	@Operation(summary = "专辑的批量上架")
	public Result batchAlbumOnSale() {
		requireAdmin();
		itemService.batchAlbumOnSale();
		return Result.ok();
	}

	@DeleteMapping("/batchAlbumOffSale")
	@TingshuLogin
	@Operation(summary = "专辑批量的下架")
	public Result batchAlbumOffSale() {
		requireAdmin();
		itemService.batchAlbumOffSale();
		return Result.ok();
	}

	//http://localhost:8500/api/search/albumInfo/channel/1
	@GetMapping("/channel/{c1Id}")
	@Operation(summary = "根据频道id查询专辑列表")
	public Result channel(@PathVariable(value = "c1Id") Long c1Id) {
		List<Map<String, Object>> result = searchService.channel(c1Id);
		return Result.ok(result);
	}

	//  http://192.168.200.1:8500/api/search/albumInfo
	@PostMapping
	@Operation(summary = "带条件的搜索")
	public Result search(@RequestBody AlbumIndexQuery albumIndexQuery) {
		AlbumSearchResponseVo albumSearchResponseVo = searchService.search(albumIndexQuery);
		return Result.ok(albumSearchResponseVo);
	}

	//http://localhost:8500/api/search/albumInfo/completeSuggest/1
	@GetMapping("/completeSuggest/{input}")
	@Operation(summary = "智能提示词")
	public Result completeSuggest(@PathVariable(value = "input") String input) {
		Set<String> set = searchService.completeSuggest(input);
		return Result.ok(set);
	}

	// Request URL: http://192.168.200.1:8500/api/search/albumInfo/936
	@GetMapping("/{albumId}")
	@TingshuLogin(required = false)
	@Operation(summary = "根据专辑id查询专辑详情")
	public Result getAlbumInfo(@PathVariable(value = "albumId") Long albumId) {
		Result<com.peng.tingshu.model.album.AlbumInfo> source = albumInfoFeignClient.getAlbumInfoAndAttrValue(albumId);
		if (source == null || !Integer.valueOf(200).equals(source.getCode()) || source.getData() == null) {
			throw new com.peng.tingshu.common.execption.GuiguException(404, "专辑不存在");
		}
		com.peng.tingshu.model.album.AlbumInfo album = source.getData();
        if ((!"1".equals(album.getIsOpen()) || !"0301".equals(album.getStatus())) && !java.util.Objects.equals(album.getUserId(), com.peng.tingshu.common.util.AuthContextHolder.getUserId())) {
			if (com.peng.tingshu.common.util.AuthContextHolder.getUserId() == null) {
				throw new com.peng.tingshu.common.execption.GuiguException(403, "专辑未公开");
			}
			requireAdmin();
		}
		Map<String, Object> result = new java.util.HashMap<>(itemService.getAlbumInfo(albumId));
		result.put("albumInfo", album);
		return Result.ok(result);
	}


	@PostMapping("/preRankingToCache")
	@TingshuLogin
	@Operation(summary = "提前将Es中的排行榜数据缓存到Redis中")
	public Result preRankingToCache() {
		requireAdmin();
		itemService.preRankingToCache();
		return Result.ok();
	}

	//http://localhost:8500/api/search/albumInfo/findRankingList/1/hotScore
	@GetMapping("/findRankingList/{c1Id}/{dimension}")
	@Operation(summary = "查询排行榜")
	public Result findRankingList(@PathVariable(value = "c1Id") Long c1Id,
								  @PathVariable(value = "dimension") String dimension) {
		List<AlbumInfoIndexVo> albumInfoIndexVoList = itemService.findRankingList(c1Id, dimension);
		return Result.ok(albumInfoIndexVoList);
	}

}

