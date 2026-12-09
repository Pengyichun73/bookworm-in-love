package com.peng.tingshu.user.api;

import com.peng.tingshu.common.login.annotation.TingshuLogin;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.util.AuthContextHolder;
import com.peng.tingshu.user.service.BookshelfService;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/user/bookshelves")
public class BookshelfApiController {
    private final BookshelfService shelves;

    public BookshelfApiController(BookshelfService shelves) { this.shelves = shelves; }

    @GetMapping
    @TingshuLogin
    public Result<BookshelfService.Snapshot> read() {
        return Result.ok(shelves.read(AuthContextHolder.getUserId()));
    }

    @PutMapping
    @TingshuLogin
    public Result<BookshelfService.Snapshot> save(@RequestBody BookshelfService.Change change) {
        return Result.ok(shelves.save(AuthContextHolder.getUserId(), change));
    }
}
