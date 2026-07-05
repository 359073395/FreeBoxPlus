package io.knifer.freebox.net.websocket.converter;

import io.knifer.freebox.model.common.catvod.Result;
import io.knifer.freebox.model.common.catvod.Vod;
import io.knifer.freebox.model.common.tvbox.AbsSortXml;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class CatVodBeanConverterTest {

    @Test
    void resultToAbsSortXmlIgnoresMissingPlayUrlInListItems() {
        CatVodBeanConverter converter = new CatVodBeanConverter();
        Vod vod = new Vod();
        Result result = Result.get().vod(List.of(vod));
        AbsSortXml absSortXml;

        vod.setVodId("1");
        vod.setVodName("Demo");
        vod.setVodPlayFrom("source");
        absSortXml = converter.resultToAbsSortXml(result, "test");

        assertNotNull(absSortXml.getList());
        assertEquals(1, absSortXml.getList().getVideoList().size());
        assertEquals(List.of(), absSortXml.getList().getVideoList().get(0).getUrlBean().getInfoList());
    }

    @Test
    void vodToVideoPreservesDollarCharactersInsidePlayUrl() {
        CatVodBeanConverter converter = new CatVodBeanConverter();
        Vod vod = new Vod();

        vod.setVodId("1");
        vod.setVodName("Demo");
        vod.setVodPlayFrom("source");
        vod.setVodPlayUrl("01$https://example.com/a$b/index.m3u8");

        assertEquals(
                "https://example.com/a$b/index.m3u8",
                converter.vodToVideo(vod, "test")
                        .getUrlBean()
                        .getInfoList()
                        .get(0)
                        .getBeanList()
                        .get(0)
                        .getUrl()
        );
    }
}
