package com.peng.tingshu.common.util;

import com.peng.tingshu.common.execption.GuiguException;

public final class HeroBackground {
    private HeroBackground() {}

    public static void validate(String url, String type) {
        if (url == null && type == null) return;
        if (url == null || type == null || url.length() > 512
                || !url.matches("/media/tingshu/hero-[a-f0-9]{64}\\.(jpg|png|webp|mp4|webm)")) {
            throw new GuiguException(400, "请上传有效背景媒体，或同时清空背景地址和类型");
        }
        boolean image = url.matches(".*\\.(jpg|png|webp)$");
        if (!(image ? "image" : "video").equals(type)) {
            throw new GuiguException(400, "背景类型与文件不一致");
        }
    }
}
