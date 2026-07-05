package io.knifer.freebox.spider.builtin;

import com.google.gson.JsonObject;
import io.knifer.freebox.model.common.catvod.Vod;
import io.knifer.freebox.model.common.tvbox.SourceBean;
import io.knifer.freebox.model.s2c.GetPlayerContentDTO;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BuiltInAppYsV2SpiderTest {

    @Test
    void playerContentIncludesBrowserUserAgent() {
        JsonObject result = new BuiltInAppYsV2Spider().getPlayerContent(
                GetPlayerContentDTO.of(BuiltInAppYsV2Spider.AGGREGATE_SOURCE_KEY, "m3u8", "https://example.com/a.m3u8")
        );
        JsonObject props = result.getAsJsonObject("nameValuePairs");

        assertEquals("https://example.com/a.m3u8", props.get("url").getAsString());
        assertTrue(
                props.getAsJsonObject("header")
                        .get("User-Agent")
                        .getAsString()
                        .contains("Mozilla/5.0")
        );
    }

    @Test
    void selectPlayableSourcesKeepsVerifiedNonAdultSourcesOnly() {
        BuiltInAppYsV2Spider spider = new BuiltInAppYsV2Spider();
        SourceBean good = source("iqiyizyapi_com", "爱奇艺");
        SourceBean bad = source("wolongzyw_com", "卧龙资源");
        SourceBean adult = source("lbapiby_com", "🔞--AIvin-");

        assertEquals(List.of(good), spider.selectPlayableSources(List.of(bad, adult, good)));
    }

    @Test
    void selectPlayableSourcesSupportsDomainKeysFromMoonTvPlusConfig() {
        BuiltInAppYsV2Spider spider = new BuiltInAppYsV2Spider();
        SourceBean good = source("dbzy.tv", "Douban");
        SourceBean adult = source("155zy2.com", "\uD83D\uDD1E155");

        assertEquals(List.of(good), spider.selectPlayableSources(List.of(adult, good)));
    }

    @Test
    void groupSearchResultsCollapsesSameTitleAndShowsSourceCount() {
        BuiltInAppYsV2Spider spider = new BuiltInAppYsV2Spider();
        SourceBean sourceA = source("ikunzy_com", "iKun");
        SourceBean sourceB = source("www_moduzy_net", "Modu");
        List<Vod> grouped = spider.groupSearchResults(
                List.of(
                        vod("ikunzy_com@@100", "Movie A", "https://example.com/a.jpg"),
                        vod("www_moduzy_net@@200", " Movie   A ", "https://example.com/b.jpg"),
                        vod("ikunzy_com@@300", "Movie B", "https://example.com/c.jpg")
                ),
                List.of(sourceA, sourceB)
        );

        assertEquals(2, grouped.size());
        assertEquals("Movie A", grouped.get(0).getVodName());
        assertEquals("2源", grouped.get(0).getVodTag());
        assertTrue(grouped.get(0).getVodId().startsWith("__freebox_plus_search_group__:"));
    }

    @Test
    void normalizeSearchTitleIgnoresSpaces() {
        assertEquals("moviea", new BuiltInAppYsV2Spider().normalizeSearchTitle(" Movie   A "));
    }

    private SourceBean source(String key, String name) {
        SourceBean sourceBean = new SourceBean();

        sourceBean.setKey(key);
        sourceBean.setName(name);
        sourceBean.setApi(BuiltInAppYsV2Spider.API_NAME);
        sourceBean.setExt("https://example.com/api.php/provide/vod");

        return sourceBean;
    }

    private Vod vod(String id, String name, String pic) {
        return new Vod(id, name, pic);
    }
}
