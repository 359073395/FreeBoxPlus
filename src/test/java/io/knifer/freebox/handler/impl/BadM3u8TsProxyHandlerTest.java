package io.knifer.freebox.handler.impl;

import org.apache.commons.lang3.tuple.Pair;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BadM3u8TsProxyHandlerTest {

    private final BadM3u8TsProxyHandler handler = new BadM3u8TsProxyHandler();

    @Test
    void masterPlaylistRewritesRootRelativeChildPlaylistToAbsoluteUrl() {
        String content = "#EXTM3U\n" +
                "#EXT-X-STREAM-INF:PROGRAM-ID=1,BANDWIDTH=3608000,RESOLUTION=1920x1080\n" +
                "/20260620/SUjTjIG5/3608kb/hls/index.m3u8";
        Pair<Boolean, String> result = handler.handle(
                "https://vodcnd15.fdtnbv.com/20260620/SUjTjIG5/index.m3u8",
                content,
                "http://127.0.0.1:9978/proxy/ts/"
        );

        assertTrue(result.getLeft());
        assertFalse(result.getRight().contains("\n/20260620/"));
    }

    @Test
    void nonTsSegmentsAreEncodedForLocalProxy() {
        String content = "#EXTM3U\n" +
                "#EXT-X-KEY:METHOD=AES-128,URI=\"/videos/key.key\",IV=0x0\n" +
                "#EXTINF:4.800000,\n" +
                "index58e4D9g61gdF7c9g.jpeg";
        Pair<Boolean, String> result = handler.handle(
                "https://play.example.com/videos/20260624/index.m3u8",
                content,
                "http://127.0.0.1:9978/proxy/ts/"
        );

        assertTrue(result.getLeft());
        assertEquals(
                "#EXTM3U\n" +
                        "#EXT-X-KEY:METHOD=AES-128,URI=\"https://play.example.com/videos/key.key\",IV=0x0\n" +
                        "#EXTINF:4.800000,\n" +
                        "http://127.0.0.1:9978/proxy/ts/" +
                        "https%3A%2F%2Fplay.example.com%2Fvideos%2F20260624%2Findex58e4D9g61gdF7c9g.jpeg",
                result.getRight()
        );
    }
}
