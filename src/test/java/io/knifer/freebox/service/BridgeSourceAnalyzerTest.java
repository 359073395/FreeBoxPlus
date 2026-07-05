package io.knifer.freebox.service;

import cn.hutool.core.codec.Base64;
import io.knifer.freebox.helper.StorageHelper;
import io.knifer.freebox.model.domain.*;
import io.knifer.freebox.util.catvod.ApiConfigUtil;
import io.knifer.freebox.util.json.GsonUtil;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class BridgeSourceAnalyzerTest {

    private final BridgeSourceAnalyzer analyzer = new BridgeSourceAnalyzer();

    @Test
    void parseBase64WrappedApiConfigJson() {
        String rawJson = "{\"spider\":\"./spider.jar\",\"sites\":[]}";
        String parsed = ApiConfigUtil.parseApiConfigJson("cover**" + Base64.encode(rawJson));

        assertEquals(rawJson, parsed);
    }

    @Test
    void parseBase58ApiConfigJson() {
        String rawJson = "{\"spider\":\"./spider.jar\",\"sites\":[]}";
        String parsed = ApiConfigUtil.parseApiConfigJson("wEJqBqyeLuBVRxEMd2EeRn6WctphvXMGtBhNU9gfoPeFSuVJ4");

        assertEquals(rawJson, parsed);
    }

    @Test
    void parseBomPrefixedFreeBoxConfigJson() {
        String rawJson = "\uFEFF{\"spider\":\"../jar/spider.jar;md5;636b5d26cf1ab9f01fc98e8658617c19\",\"sites\":[{\"key\":\"Wogg\",\"name\":\"玩偶哥哥\",\"type\":3,\"api\":\"csp_Wogg\",\"searchable\":1}]}";
        String parsed = ApiConfigUtil.parseApiConfigJson(rawJson);
        FreeBoxApiConfig apiConfig = GsonUtil.fromJson(parsed, FreeBoxApiConfig.class);

        assertNotNull(apiConfig);
        assertEquals("../jar/spider.jar;md5;636b5d26cf1ab9f01fc98e8658617c19", apiConfig.getSpider());
        assertEquals(1, apiConfig.getSites().size());
        assertEquals("csp_Wogg", apiConfig.getSites().get(0).getApi());
    }

    @Test
    void classifyMixedMoonTvPlusFreeBoxConfigWithAppYsV2AsPcDirect() {
        FreeBoxApiConfig apiConfig = new FreeBoxApiConfig();
        FreeBoxSourceBean androidSite = new FreeBoxSourceBean();
        FreeBoxSourceBean appYsV2Site = new FreeBoxSourceBean();

        androidSite.setKey("Wogg");
        androidSite.setName("玩偶哥哥");
        androidSite.setType(3);
        androidSite.setApi("csp_Wogg");
        appYsV2Site.setKey("ikunzy_com");
        appYsV2Site.setName("iKun资源");
        appYsV2Site.setType(3);
        appYsV2Site.setApi("csp_AppYsV2");
        appYsV2Site.setExt("https://ikunzyapi.com/api.php/provide/vod");
        apiConfig.setSpider("../jar/spider.jar;md5;636b5d26cf1ab9f01fc98e8658617c19");
        apiConfig.setSites(List.of(androidSite, appYsV2Site));

        BridgeSourceAnalysisResult result = analyzer.analyze(
                "https://raw.githubusercontent.com/359073395/MoonTVPlus/refs/heads/main/freebox_config.json",
                apiConfig
        );

        assertEquals(BridgeSourceAnalysisStatus.PC_DIRECT, result.getStatus());
        assertTrue(result.getDiagnostics().stream().anyMatch(d -> d.contains("AppYsV2")));
    }

    @Test
    void convertMoonTvPlusApiSiteConfigToAppYsV2Sources() {
        String rawJson = """
                {"cache_time":7200,"api_site":{"iqiyizyapi.com":{"name":"IQIYI","api":"https://iqiyizyapi.com/api.php/provide/vod","detail":"https://iqiyizyapi.com"}}}
                """;
        String parsed = ApiConfigUtil.parseApiConfigJson(rawJson);
        FreeBoxApiConfig apiConfig = GsonUtil.fromJson(parsed, FreeBoxApiConfig.class);

        assertNotNull(apiConfig);
        assertEquals(1, apiConfig.getSites().size());
        assertEquals("iqiyizyapi_com", apiConfig.getSites().get(0).getKey());
        assertEquals("IQIYI", apiConfig.getSites().get(0).getName());
        assertEquals("csp_AppYsV2", apiConfig.getSites().get(0).getApi());
        assertEquals("https://iqiyizyapi.com/api.php/provide/vod", apiConfig.getSites().get(0).getExt());
    }

    @Test
    void parseBase58MoonTvPlusApiSiteConfig() {
        String encoded = "29dEVQ8SUwQwNBvRio55EVLUmfDGTJ4br846sWY1fxaYnTVjpac4dVaZ5zAZAVp9tRymVs8u9wsYnPVa1Y4bwKcuHp4EMNDqHDDwoWqKwPvhMsPvM5uWWHEb1dZxxh7RJUetCFZuAg5Y5fQQCzTENzPqy7181ZeudxK3S3YmFrdP5voxqip3yLtmHtCiGaL7cbsQbTX5XvEudg8";
        FreeBoxApiConfig apiConfig = GsonUtil.fromJson(
                ApiConfigUtil.parseApiConfigJson(encoded),
                FreeBoxApiConfig.class
        );

        assertNotNull(apiConfig);
        assertEquals(1, apiConfig.getSites().size());
        assertEquals("csp_AppYsV2", apiConfig.getSites().get(0).getApi());
    }

    @Test
    void resolveRelativeSpiderUrlLikeMoonTvPlusRawConfig() {
        String resolved = analyzer.resolveSpiderUrl(
                "https://raw.githubusercontent.com/359073395/MoonTVPlus/refs/heads/main/freebox_config.json",
                "../jar/spider.jar;md5;636b5d26cf1ab9f01fc98e8658617c19"
        );

        assertEquals(
                "https://raw.githubusercontent.com/359073395/MoonTVPlus/refs/heads/jar/spider.jar",
                resolved
        );
    }

    @Test
    void classifyDexJarAsAndroidBridgeRequired() throws IOException {
        Path jarPath = Files.createTempFile("freebox-plus-dex", ".jar");
        FreeBoxApiConfig apiConfig = createApiConfig(jarPath.toUri().toString());

        writeJar(jarPath, "classes.dex");
        BridgeSourceAnalysisResult result = analyzer.analyze("file:///tmp/config.json", apiConfig);

        assertEquals(BridgeSourceAnalysisStatus.ANDROID_BRIDGE_REQUIRED, result.getStatus());
        assertTrue(result.getDiagnostics().stream().anyMatch(d -> d.contains("classes.dex")));
        Files.deleteIfExists(jarPath);
    }

    @Test
    void classifyPlainJarAsPcDirect() throws IOException {
        Path jarPath = Files.createTempFile("freebox-plus-java", ".jar");
        FreeBoxApiConfig apiConfig = createApiConfig(jarPath.toUri().toString());

        writeJar(jarPath, "com/github/catvod/spider/Test.class");
        BridgeSourceAnalysisResult result = analyzer.analyze("file:///tmp/config.json", apiConfig);

        assertEquals(BridgeSourceAnalysisStatus.PC_DIRECT, result.getStatus());
        Files.deleteIfExists(jarPath);
    }

    @Test
    void classifyUnavailableMoonTvPlusStyleJarAsAndroidBridgeRequired() {
        FreeBoxApiConfig apiConfig = createApiConfig("../jar/spider.jar;md5;abc");
        BridgeSourceAnalysisResult result = analyzer.analyze(
                URI.create("file:///tmp/moontv/freebox_config.json").toString(),
                apiConfig
        );

        assertEquals(BridgeSourceAnalysisStatus.ANDROID_BRIDGE_REQUIRED, result.getStatus());
        assertTrue(result.getDiagnostics().stream().anyMatch(d -> d.contains("无法下载") || d.contains("读取")));
    }

    @Test
    void persistBridgeSourceProfile() {
        BridgeSourceAnalysisResult result = new BridgeSourceAnalysisResult();

        result.setStatus(BridgeSourceAnalysisStatus.ANDROID_BRIDGE_REQUIRED);
        result.setName("MoonTVPlus-style source");
        result.setConfigUrl("https://example.invalid/freebox_config.json");
        result.setDiagnostics(List.of("Spider Jar包含classes.dex，是安卓端Spider，需要通过安卓端配对桥接。"));

        BridgeSourceProfile profile = BridgeSourceProfile.of(result);
        StorageHelper.save(profile);

        BridgeSourceProfile saved = StorageHelper.find(profile.getId(), BridgeSourceProfile.class).orElseThrow();

        assertEquals(profile.getConfigUrl(), saved.getConfigUrl());
        assertEquals(BridgeSourceAnalysisStatus.ANDROID_BRIDGE_REQUIRED, saved.getStatus());
        StorageHelper.delete(profile);
        assertTrue(StorageHelper.find(profile.getId(), BridgeSourceProfile.class).isEmpty());
    }

    private FreeBoxApiConfig createApiConfig(String spider) {
        FreeBoxSourceBean sourceBean = new FreeBoxSourceBean();
        FreeBoxApiConfig apiConfig = new FreeBoxApiConfig();

        sourceBean.setKey("Wogg");
        sourceBean.setName("MoonTVPlus-style source");
        sourceBean.setType(3);
        sourceBean.setApi("csp_Wogg");
        sourceBean.setSearchable(1);

        apiConfig.setSpider(spider);
        apiConfig.setSites(List.of(sourceBean));

        return apiConfig;
    }

    private void writeJar(Path jarPath, String entryName) throws IOException {
        try (JarOutputStream jarOutputStream = new JarOutputStream(Files.newOutputStream(jarPath))) {
            jarOutputStream.putNextEntry(new JarEntry(entryName));
            jarOutputStream.write(new byte[]{1, 2, 3});
            jarOutputStream.closeEntry();
        }
    }
}
