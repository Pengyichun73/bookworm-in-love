package com.peng.tingshu.user.api;

import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.user.service.PublicCreatorService;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/user/creators")
public class PublicCreatorApiController {
    private final PublicCreatorService creators;

    public PublicCreatorApiController(PublicCreatorService creators) { this.creators = creators; }

    @GetMapping
    public Result search(@RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "1") int page,
                         @RequestParam(defaultValue = "20") int size) { return Result.ok(creators.search(q, page, size)); }

    @GetMapping("/{id}")
    public Result profile(@PathVariable long id) { return Result.ok(creators.profile(id)); }

    @GetMapping("/{id}/albums")
    public Result albums(@PathVariable long id, @RequestParam(defaultValue = "1") int page,
                         @RequestParam(defaultValue = "12") int size) { return Result.ok(creators.albums(id, page, size)); }

    @GetMapping("/{id}/tracks")
    public Result tracks(@PathVariable long id) { return Result.ok(creators.popularTracks(id)); }

    @GetMapping("/tracks/search")
    public Result searchTracks(@RequestParam String q, @RequestParam(defaultValue = "1") int page,
                               @RequestParam(defaultValue = "20") int size) {
        return Result.ok(creators.searchTracks(q, page, size));
    }
}
