package com.peng.tingshu.album.api;

import com.peng.tingshu.common.minio.service.FileUploadService;
import com.peng.tingshu.common.login.annotation.TingshuLogin;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.album.service.CoverPaletteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

@Tag(name = "上传管理接口")
@RestController
@RequestMapping("api/album")
@Slf4j
public class FileUploadApiController {

    @Autowired
    private FileUploadService fileUploadService;

    @Autowired
    private CoverPaletteService coverPaletteService;

    @Autowired
    private com.peng.tingshu.album.service.HeroMediaService heroMediaService;

    @Autowired
    private com.peng.tingshu.album.service.CanvasMediaService canvasMediaService;

    @PostMapping("/fileUpload/canvas")
    @TingshuLogin
    @Operation(summary = "上传并规范化声音 Canvas")
    public Result<java.util.Map<String, Object>> canvasUpload(@RequestParam("file") MultipartFile file) {
        return Result.ok(canvasMediaService.upload(file));
    }

    @PostMapping("/heroUpload")
    @TingshuLogin
    @Operation(summary = "上传页面背景图片或视频")
    public Result<java.util.Map<String, String>> heroUpload(@RequestParam("file") MultipartFile file) {
        return Result.ok(heroMediaService.upload(file));
    }

    @PostMapping("/avatarUpload")
    @TingshuLogin
    @Operation(summary = "上传个人头像")
    public Result<String> avatarUpload(MultipartFile file) {
        if (file == null || file.isEmpty() || file.getSize() > 5L * 1024 * 1024) {
            throw new com.peng.tingshu.common.execption.GuiguException(400, "请选择不超过 5 MB 的头像图片");
        }
        return Result.ok(fileUploadService.fileUploadService(file));
    }

//    http://localhost:8500/api/album/fileUpload
    @PostMapping("/fileUpload")
    @TingshuLogin
    @Operation(summary = "文件上传")
    public Result fileUpload(MultipartFile file, @RequestParam(required = false) String paletteColor) {
        // VPNBmOhtQbRp629d4aae872b694bbdc3da9b522ace5d.jpg
        String picUrl = fileUploadService.fileUploadService(file);
        coverPaletteService.save(file, picUrl, paletteColor);
        return Result.ok(picUrl);
    }
}
