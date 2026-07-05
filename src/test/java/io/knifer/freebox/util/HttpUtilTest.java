package io.knifer.freebox.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HttpUtilTest {

    @Test
    void parseUrlPreservesQueryStringSeparators() {
        assertEquals(
                "https://pz.v88.qzz.io/?format=2&source=full",
                HttpUtil.parseUrl("https://pz.v88.qzz.io?format=2&source=full")
        );
    }

    @Test
    void parseUrlEncodesUnicodePath() {
        assertEquals(
                "https://example.com/video/%E7%AC%AC01%E9%9B%86/index.m3u8",
                HttpUtil.parseUrl("https://example.com/video/第01集/index.m3u8")
        );
    }

    @Test
    void resolveRelativeHandlesRootRelativeHlsChildPlaylist() {
        assertEquals(
                "https://vod.example.com/20260620/abc/3608kb/hls/index.m3u8",
                UrlUtil.resolveRelative(
                        "/20260620/abc/3608kb/hls/index.m3u8",
                        "https://vod.example.com/20260620/abc/"
                )
        );
    }
}
