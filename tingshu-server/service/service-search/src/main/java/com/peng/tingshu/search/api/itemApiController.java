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

	//专辑的上架（es中）
	@PostMapping("/albumOnSale/{albumId}")
	@Operation(summary = "专辑上架")
	public Result albumOnSale(@PathVariable(value = "albumId") Long albumId) {
		itemService.albumOnSale(albumId);
		return Result.ok();
	}

	@DeleteMapping("/albumOffSale/{albumId}")
	@Operation(summary = "专辑的下架")
	public Result albumOffSale(@PathVariable(value = "albumId") Long albumId) {
		itemService.albumOffSale(albumId);
		return Result.ok();
	}

	/**
	 * 批量上架专辑到es中
	 * TODO(定时从数据库中将所有的专辑查询到 然后同步给es)
	 */

	@PostMapping("/batchAlbumOnSale")
	@Operation(summary = "专辑的批量上架")
	public Result batchAlbumOnSale() {
		for (int i = 1; i <= 1577; i++) {
			itemService.albumOnSale((long) i);
		}
		return Result.ok();
	}

	@DeleteMapping("/batchAlbumOffSale")
	@Operation(summary = "专辑批量的下架")
	public Result batchAlbumOffSale() {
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
	@Operation(summary = "根据专辑id查询专辑详情")
	@PengCacheable(
			cacheKey = RedisConstant.ALBUM_INFO_PREFIX + "#{#args[0]}",
			lockKey = RedisConstant.ALBUM_LOCK_SUFFIX + "#{#args[0]}",
			bloomKey = "#{#args[0]}",
			enableBloomFilter = true,
			enableLock = true
	)
	public Result getAlbumInfo(@PathVariable(value = "albumId") Long albumId) {
		Map<String, Object> result = itemService.getAlbumInfo(albumId);
		return Result.ok(result);
	}


	@PostMapping("/preRankingToCache")
	@Operation(summary = "提前将Es中的排行榜数据缓存到Redis中")
	public Result preRankingToCache() {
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

