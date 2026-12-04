package com.peng.tingshu.vo.album;

import jakarta.validation.constraints.Size;

public record CatalogQuery(@Size(max = 80) String keyword, Long albumId, Long trackId,
                           @Size(max = 20) String mode, boolean comments) {
}
